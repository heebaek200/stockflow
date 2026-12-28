package com.stockflow.stockflow.translation.service;

import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.translation.dto.TranslationKey;
import com.stockflow.stockflow.translation.entity.TranslationResourceType;
import java.time.Duration;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.*;

/** 작업 복구 후보 조회와 정리 소유권은 MySQL 시각으로 판정한다. 외부 호출을 수행하지 않는다. */
@Repository
@Transactional(isolation=Isolation.READ_COMMITTED)
public class TranslationMaintenanceStore {
    public static final String JOB="translation-invalid-cleanup";
    public record Candidate(long id,TranslationKey key,AccountPrincipal principal) {}
    public record CleanupLease(String owner,long fence) {}
    public record Batch(boolean owned,int deleted,boolean completed) {}
    private final JdbcTemplate jdbc;
    public TranslationMaintenanceStore(JdbcTemplate jdbc) { this.jdbc=jdbc; }
    public List<Candidate> recoverable(String policy,int maximum,int limit,long afterId) {
        return jdbc.query("""
                SELECT * FROM translation_entry WHERE invalidated_at IS NULL AND policy_version=? AND attempt_count<? AND id>? AND
                ((status='PENDING' AND (next_attempt_at IS NULL OR next_attempt_at<=UTC_TIMESTAMP(6)))
                 OR (status='PROCESSING' AND lease_until<=UTC_TIMESTAMP(6))
                 OR (status='FAILED' AND next_attempt_at<=UTC_TIMESTAMP(6)))
                ORDER BY id LIMIT ?
                """,(rs,row)->new Candidate(rs.getLong("id"),new TranslationKey(TranslationResourceType.valueOf(rs.getString("resource_type")),
                rs.getLong("resource_id"),rs.getString("field_name"),rs.getLong("source_version"),rs.getString("target_language"),rs.getString("policy_version")),
                new AccountPrincipal(rs.getLong("requested_by_id"),AccountRole.valueOf(rs.getString("requested_by_type")),null)),policy,maximum,afterId,limit);
    }
    /** 만료 시 마지막 허용 시도를 소진한 작업은 성공으로 오인하지 않고 종료한다. */
    public int finishExhausted(String policy,int maximum) {
        return jdbc.update("""
                UPDATE translation_entry SET status='FAILED',failure_code='PROVIDER_UNAVAILABLE',next_attempt_at=NULL,
                lease_owner=NULL,lease_until=NULL,updated_at=UTC_TIMESTAMP(6)
                WHERE policy_version=? AND invalidated_at IS NULL AND attempt_count>=? AND
                (status='PENDING' OR (status='PROCESSING' AND lease_until<=UTC_TIMESTAMP(6)) OR (status='FAILED' AND next_attempt_at IS NOT NULL))
                """,policy,maximum);
    }
    public Optional<CleanupLease> claimCleanup(Duration duration,boolean recoveryOnly) {
        if(!recoveryOnly) jdbc.update("INSERT IGNORE INTO translation_cleanup_lease(job_key,fence) VALUES (?,0)",JOB);
        String owner=UUID.randomUUID().toString();
        int changed=jdbc.update("""
                UPDATE translation_cleanup_lease SET lease_owner=?,fence=fence+1,lease_until=TIMESTAMPADD(MICROSECOND,?,UTC_TIMESTAMP(6))
                WHERE job_key=? AND (lease_until IS NULL OR lease_until<=UTC_TIMESTAMP(6))
                AND (last_completed_at IS NULL OR DATE(TIMESTAMPADD(HOUR,9,last_completed_at))<DATE(TIMESTAMPADD(HOUR,9,UTC_TIMESTAMP(6))))
                """+(recoveryOnly ? " AND lease_owner IS NOT NULL" : ""),owner,duration.toNanos()/1000,JOB);
        return changed==0 ? Optional.empty() : Optional.of(new CleanupLease(owner,jdbc.queryForObject(
                "SELECT fence FROM translation_cleanup_lease WHERE job_key=? AND lease_owner=?",Long.class,JOB,owner)));
    }
    /** 소유권 행을 잠근 짧은 트랜잭션에서만 삭제한다. 임대를 갱신하지 않는다. */
    public Batch deleteBatch(CleanupLease lease,int limit) {
        var owns=jdbc.queryForList("SELECT fence FROM translation_cleanup_lease WHERE job_key=? AND lease_owner=? AND fence=? AND lease_until>UTC_TIMESTAMP(6) FOR UPDATE",
                Long.class,JOB,lease.owner(),lease.fence());
        if(owns.isEmpty()) return new Batch(false,0,false);
        int deleted=jdbc.update("DELETE FROM translation_entry WHERE invalidated_at IS NOT NULL ORDER BY invalidated_at,id LIMIT ?",limit);
        // 마지막 삭제도 임대가 유효한 트랜잭션만 커밋한다.
        if(jdbc.queryForObject("SELECT COUNT(*) FROM translation_cleanup_lease WHERE job_key=? AND lease_owner=? AND fence=? AND lease_until>UTC_TIMESTAMP(6)",
                Long.class,JOB,lease.owner(),lease.fence())!=1L) throw new IllegalStateException("정리 임대 만료");
        boolean completed=jdbc.queryForObject("SELECT COUNT(*) FROM (SELECT id FROM translation_entry WHERE invalidated_at IS NOT NULL LIMIT 1) remaining",Long.class)==0;
        if(completed) jdbc.update("UPDATE translation_cleanup_lease SET last_completed_at=UTC_TIMESTAMP(6),lease_owner=NULL,lease_until=NULL WHERE job_key=? AND lease_owner=? AND fence=?",JOB,lease.owner(),lease.fence());
        return new Batch(true,deleted,completed);
    }
    public long overdueCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM translation_entry WHERE invalidated_at<=TIMESTAMPADD(HOUR,-24,UTC_TIMESTAMP(6))",Long.class);
    }
    public java.time.LocalDateTime databaseNow() {
        return jdbc.queryForObject("SELECT UTC_TIMESTAMP(6)",java.time.LocalDateTime.class);
    }
}
