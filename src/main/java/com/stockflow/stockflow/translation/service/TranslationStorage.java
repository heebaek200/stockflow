package com.stockflow.stockflow.translation.service;

import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.translation.dto.TranslationKey;
import com.stockflow.stockflow.translation.entity.TranslationResourceType;
import com.stockflow.stockflow.translation.provider.TranslationSendDenied;
import java.time.Duration;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.*;

/** 저장 계층의 원자적 생성·선점·완료·재사용만 제공한다. 외부 호출과 작업 실행은 하지 않는다. */
@Repository
@Transactional(isolation=Isolation.READ_COMMITTED)
public class TranslationStorage {
    public record Lease(long entryId,TranslationKey key,String owner,long fence) {}
    public record Entry(long id,TranslationKey key,String status,String text,String failure,int attempts) {}
    private static final String KEY="resource_type=? AND resource_id=? AND field_name=? AND source_version=? AND target_language=? AND policy_version=?";
    private final JdbcTemplate jdbc;
    private final TranslationSourceAccess sources;
    public TranslationStorage(JdbcTemplate jdbc,TranslationSourceAccess sources) { this.jdbc=jdbc; this.sources=sources; }

    public OptionalLong findOrCreate(AccountPrincipal principal,TranslationKey key) {
        if(!sources.lockCurrent(principal,key)) return OptionalLong.empty();
        jdbc.update("""
                INSERT INTO translation_entry(resource_type,resource_id,field_name,source_version,target_language,policy_version,
                  requested_by_type,requested_by_id,status,fence,attempt_count,created_at,updated_at)
                VALUES (?,?,?,?,?,?,?,?,'PENDING',0,0,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                ON DUPLICATE KEY UPDATE id=id
                """,args(key,principal.role().name(),principal.accountId()));
        return OptionalLong.of(jdbc.queryForObject("SELECT id FROM translation_entry WHERE "+KEY,Long.class,args(key)));
    }

    public Optional<Lease> claim(AccountPrincipal principal,TranslationKey key,Duration leaseDuration) {
        if(leaseDuration==null || leaseDuration.isNegative() || leaseDuration.toNanos()/1000<=0) {
            throw new IllegalArgumentException("양수 임대 시간이 필요합니다.");
        }
        long micros=leaseDuration.toNanos()/1000;
        if(!sources.lockCurrent(principal,key)) return Optional.empty();
        String owner=UUID.randomUUID().toString();
        List<Object> parameters=new ArrayList<>(List.of(owner,micros,principal.role().name(),principal.accountId()));
        parameters.addAll(Arrays.asList(args(key)));
        int changed=jdbc.update("""
                UPDATE translation_entry SET status='PROCESSING',lease_owner=?,fence=fence+1,
                  lease_until=TIMESTAMPADD(MICROSECOND,?,UTC_TIMESTAMP(6)),requested_by_type=?,requested_by_id=?,updated_at=UTC_TIMESTAMP(6)
                WHERE
                """+KEY+" AND invalidated_at IS NULL AND (next_attempt_at IS NULL OR next_attempt_at<=UTC_TIMESTAMP(6))"
                +" AND (status='PENDING' OR (status='PROCESSING' AND lease_until<=UTC_TIMESTAMP(6)))",parameters.toArray());
        if(changed==0) return Optional.empty();
        return Optional.of(jdbc.queryForObject("SELECT id,fence FROM translation_entry WHERE lease_owner=? AND "+KEY,
                (rs,row) -> new Lease(rs.getLong("id"),key,owner,rs.getLong("fence")),prepend(owner,args(key))));
    }

    /** 공급자 응답 검증이 끝난 문자열만 전달한다. 상태·소유권·세대·DB 임대 시각을 마지막 UPDATE에서도 대조한다. */
    public boolean complete(AccountPrincipal principal,Lease lease,String validatedText) {
        if(validatedText==null || validatedText.isBlank()) throw new IllegalArgumentException("빈 번역은 완료할 수 없습니다.");
        if(!sources.lockCurrent(principal,lease.key())) return false;
        List<Object> parameters=new ArrayList<>(List.of(validatedText,lease.entryId(),lease.owner(),lease.fence(),
                principal.role().name(),principal.accountId()));
        parameters.addAll(Arrays.asList(args(lease.key())));
        return jdbc.update("""
                UPDATE translation_entry SET status='COMPLETED',translated_text=?,lease_owner=NULL,lease_until=NULL,updated_at=UTC_TIMESTAMP(6)
                WHERE id=? AND lease_owner=? AND fence=? AND requested_by_type=? AND requested_by_id=? AND
                """+KEY+" AND status='PROCESSING' AND invalidated_at IS NULL AND lease_until>UTC_TIMESTAMP(6)",parameters.toArray())==1;
    }

    public Optional<String> findReusable(AccountPrincipal principal,TranslationKey key) {
        if(!sources.lockCurrent(principal,key)) return Optional.empty();
        var rows=jdbc.queryForList("SELECT translated_text FROM translation_entry WHERE "+KEY
                +" AND status='COMPLETED' AND invalidated_at IS NULL",String.class,args(key));
        return rows.isEmpty() ? Optional.empty() : Optional.ofNullable(rows.getFirst());
    }

    /** 원문 권한 확인 전에는 이 내부 메타데이터를 API 응답으로 사용하지 않는다. */
    public Optional<Entry> entry(long id) {
        var rows=jdbc.query("SELECT * FROM translation_entry WHERE id=?",(rs,row) -> new Entry(rs.getLong("id"),
                new TranslationKey(TranslationResourceType.valueOf(rs.getString("resource_type")),rs.getLong("resource_id"),
                        rs.getString("field_name"),rs.getLong("source_version"),rs.getString("target_language"),rs.getString("policy_version")),
                rs.getString("status"),rs.getString("translated_text"),rs.getString("failure_code"),rs.getInt("attempt_count")),id);
        return rows.stream().findFirst();
    }
    public Optional<Entry> state(AccountPrincipal principal,TranslationKey key) {
        if(!sources.lockCurrent(principal,key)) return Optional.empty();
        var ids=jdbc.queryForList("SELECT id FROM translation_entry WHERE "+KEY,Long.class,args(key));
        return ids.isEmpty() ? Optional.empty() : entry(ids.getFirst());
    }
    public void prepareRetry(AccountPrincipal principal,TranslationKey key,int maximum) {
        if(!sources.lockCurrent(principal,key)) return;
        jdbc.update("UPDATE translation_entry SET status='PENDING',failure_code=NULL,next_attempt_at=NULL,updated_at=UTC_TIMESTAMP(6) WHERE "
                +KEY+" AND status='FAILED' AND invalidated_at IS NULL AND attempt_count<? AND next_attempt_at<=UTC_TIMESTAMP(6)",args(key,maximum));
    }
    /** 호출자는 부모 순서로 정렬한다. 전체 항목의 허가를 한 트랜잭션에서 확인한다. */
    public void confirmAll(AccountPrincipal principal,List<Lease> leases) {
        for(var lease:leases) {
            if(!sources.lockCurrent(principal,lease.key()) || !owns(principal,lease)) throw new TranslationSendDenied("PROVIDER_UNAVAILABLE");
        }
    }
    public void recordAttempts(AccountPrincipal principal,List<Lease> leases,int maximum) {
        confirmAll(principal,leases);
        for(var lease:leases) {
            if(jdbc.update("UPDATE translation_entry SET attempt_count=attempt_count+1,updated_at=UTC_TIMESTAMP(6) WHERE id=? AND lease_owner=? AND fence=? AND attempt_count<?",
                    lease.entryId(),lease.owner(),lease.fence(),maximum)!=1) throw new TranslationSendDenied("ATTEMPT_LIMIT");
        }
    }
    public void fail(AccountPrincipal principal,Lease lease,String code,Duration retryDelay) {
        if(!sources.lockCurrent(principal,lease.key())) return;
        Long micros=retryDelay==null ? null : retryDelay.toNanos()/1000;
        jdbc.update("""
                UPDATE translation_entry SET status='FAILED',failure_code=?,next_attempt_at=CASE WHEN ? IS NULL THEN NULL ELSE TIMESTAMPADD(MICROSECOND,?,UTC_TIMESTAMP(6)) END,
                  lease_owner=NULL,lease_until=NULL,updated_at=UTC_TIMESTAMP(6)
                WHERE id=? AND lease_owner=? AND fence=? AND status='PROCESSING' AND invalidated_at IS NULL
                """,code,micros,micros,lease.entryId(),lease.owner(),lease.fence());
    }
    private boolean owns(AccountPrincipal principal,Lease lease) {
        return Long.valueOf(1).equals(jdbc.queryForObject("""
                SELECT COUNT(*) FROM translation_entry WHERE id=? AND lease_owner=? AND fence=? AND status='PROCESSING'
                AND invalidated_at IS NULL AND lease_until>UTC_TIMESTAMP(6) AND requested_by_type=? AND requested_by_id=? AND
                """+KEY,Long.class,prepend(lease.entryId(),prepend(lease.owner(),prepend(lease.fence(),
                        prepend(principal.role().name(),prepend(principal.accountId(),args(lease.key()))))))));
    }

    private static Object[] args(TranslationKey key,Object... extra) {
        List<Object> result=new ArrayList<>(List.of(key.type().name(),key.resourceId(),key.field(),key.sourceVersion(),key.language(),key.policyVersion()));
        result.addAll(Arrays.asList(extra));
        return result.toArray();
    }
    private static Object[] prepend(Object first,Object[] values) {
        List<Object> result=new ArrayList<>(); result.add(first); result.addAll(Arrays.asList(values)); return result.toArray();
    }
}
