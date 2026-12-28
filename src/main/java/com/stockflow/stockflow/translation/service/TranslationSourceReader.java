package com.stockflow.stockflow.translation.service;

import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.board.service.OwnerBoardService;
import com.stockflow.stockflow.translation.dto.*;
import com.stockflow.stockflow.translation.dto.TranslationRequest.Target;
import com.stockflow.stockflow.translation.entity.TranslationResourceType;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** 현재 원문을 서버에서 읽는다. 잠금은 이 짧은 DB 트랜잭션 안에서만 유지한다. */
@Service
@Transactional(isolation=Isolation.READ_COMMITTED)
public class TranslationSourceReader {
    public static final Comparator<Target> ORDER=Comparator.comparing((Target t)-> t.type().parentTable()!=null ? t.type().parentTable() : t.type().table())
            .thenComparingLong(t -> t.postId()!=null ? t.postId() : t.id()).thenComparing(t->t.type().name()).thenComparingLong(Target::id);
    public record Source(Target target,String field,String text) {
        public TranslationKey key(String language,String policy) { return new TranslationKey(target.type(),target.id(),field,target.version(),language,policy); }
    }
    private final JdbcTemplate jdbc;
    private final TranslationSourceAccess access;
    private final StoreAuthorization authorization;
    public TranslationSourceReader(JdbcTemplate jdbc,TranslationSourceAccess access,StoreAuthorization authorization) {
        this.jdbc=jdbc; this.access=access; this.authorization=authorization;
    }
    public List<Source> read(AccountPrincipal p,List<Target> targets) {
        // 겹치는 요청도 같은 부모 순서로 잠근다. 응답은 원래 요청 순서를 유지한다.
        var ordered=new ArrayList<>(targets);
        ordered.sort(ORDER);
        Map<Target,List<Source>> resolved=new HashMap<>();
        for(var target:ordered) resolved.put(target,one(p,target));
        return targets.stream().flatMap(t -> resolved.get(t).stream()).toList();
    }
    public Target targetFor(TranslationKey key) {
        var rows=jdbc.queryForList("SELECT * FROM "+key.type().table()+" WHERE id=?",key.resourceId());
        if(rows.isEmpty()) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        var row=rows.getFirst(); Long post=null,store=null;
        if(key.type().parentTable()!=null) {
            post=((Number)row.get(key.type().parentColumn())).longValue();
            var parents=jdbc.queryForList("SELECT * FROM "+key.type().parentTable()+" WHERE id=?",post);
            if(parents.isEmpty()) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
            row=parents.getFirst();
        }
        if(!key.type().ownerBoard()) store=((Number)row.get("store_id")).longValue();
        return new Target(key.type(),key.resourceId(),key.sourceVersion(),List.of(key.field()),store,post);
    }
    private List<Source> one(AccountPrincipal p,Target target) {
        if(p==null) throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        String accountTable=p.role()==com.stockflow.stockflow.account.security.AccountRole.OWNER ? "owner" : "staff";
        if(jdbc.queryForObject("SELECT COUNT(*) FROM "+accountTable+" WHERE id=?"+(accountTable.equals("staff") ? " AND deleted_at IS NULL" : ""),
                Long.class,p.accountId())!=1L) throw new BusinessException(ErrorCode.ACCESS_DENIED);
        var type=target.type();
        if(type.ownerBoard()) OwnerBoardService.requireOwner(p);
        else if(type==TranslationResourceType.ITEM) authorization.requireInventoryRead(p,target.storeId());
        else authorization.require(p,target.storeId(),StoreAuthorization.Permission.STORE_READ);
        var rows=jdbc.queryForList("SELECT * FROM "+type.table()+" WHERE id=?",target.id());
        if(rows.isEmpty()) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        var row=rows.getFirst();
        if(row.get("deleted_at")!=null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        if(type.parentTable()!=null) {
            if(((Number)row.get(type.parentColumn())).longValue()!=target.postId()) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
            var parents=jdbc.queryForList("SELECT * FROM "+type.parentTable()+" WHERE id=?",target.postId());
            if(parents.isEmpty() || parents.getFirst().get("deleted_at")!=null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
            if(!type.ownerBoard() && ((Number)parents.getFirst().get("store_id")).longValue()!=target.storeId()) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        } else if(!type.ownerBoard() && ((Number)row.get("store_id")).longValue()!=target.storeId()) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        if(((Number)row.get("translation_source_version")).longValue()!=target.version()) throw new BusinessException(ErrorCode.CONFLICT);
        if(!access.lockCurrent(p,type,target.id(),target.version())) {
            var current=jdbc.queryForList("SELECT translation_source_version,deleted_at FROM "+type.table()+" WHERE id=?",target.id());
            throw new BusinessException(!current.isEmpty() && current.getFirst().get("deleted_at")==null
                    && ((Number)current.getFirst().get("translation_source_version")).longValue()!=target.version() ? ErrorCode.CONFLICT : ErrorCode.RESOURCE_NOT_FOUND);
        }
        row=jdbc.queryForMap("SELECT * FROM "+type.table()+" WHERE id=?",target.id());
        var result=new ArrayList<Source>();
        for(String field:target.fields()) result.add(new Source(target,field,(String)row.get(field)));
        return result;
    }
}
