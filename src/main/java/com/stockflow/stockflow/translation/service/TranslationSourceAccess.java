package com.stockflow.stockflow.translation.service;

import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.board.service.OwnerBoardService;
import com.stockflow.stockflow.translation.dto.TranslationKey;
import com.stockflow.stockflow.translation.entity.TranslationResourceType;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;

/** 기존 원본 읽기 권한을 재사용하고 부모 → 원문 순서의 짧은 잠금으로 수정·삭제와 직렬화한다. */
@Component
@Transactional(propagation=Propagation.MANDATORY)
public class TranslationSourceAccess {
    private final JdbcTemplate jdbc;
    private final StoreAuthorization authorization;
    public TranslationSourceAccess(JdbcTemplate jdbc,StoreAuthorization authorization) {
        this.jdbc=jdbc; this.authorization=authorization;
    }

    public boolean lockCurrent(AccountPrincipal principal,TranslationKey key) {
        return lockCurrent(principal,key.type(),key.resourceId(),key.sourceVersion());
    }

    public boolean lockCurrent(AccountPrincipal principal,TranslationResourceType type,long resourceId,long sourceVersion) {
        if(principal==null) throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        if(type.ownerBoard()) OwnerBoardService.requireOwner(principal);
        String metadata=type.parentTable()!=null ? type.parentColumn()+" AS parent_id" : "id";
        Map<String,Object> initial=one(type.table(),resourceId,metadata,false);
        if(initial==null) return false;
        Long parentId=type.parentTable()!=null ? ((Number)initial.get("parent_id")).longValue() : null;
        Map<String,Object> parent=null;
        if(parentId!=null) {
            parent=one(type.parentTable(),parentId,"deleted_at"+(type.ownerBoard() ? "" : ",store_id"),true);
            if(parent==null || parent.get("deleted_at")!=null) return false;
        }
        var source=one(type.table(),resourceId,"translation_source_version,deleted_at"
                +(parentId==null ? "" : ","+type.parentColumn()+" AS parent_id")
                +(parentId==null && !type.ownerBoard() ? ",store_id" : ""),true);
        boolean current=source!=null && source.get("deleted_at")==null
                && ((Number)source.get("translation_source_version")).longValue()==sourceVersion
                && (parentId==null || ((Number)source.get("parent_id")).longValue()==parentId);
        if(!current) return false;
        // 잠금 대기 중 권한이 회수될 수 있으므로 저장·조회 직전의 최신 권한을 검사한다.
        if(!type.ownerBoard()) {
            long store=((Number)(parentId==null ? source : parent).get("store_id")).longValue();
            if(type==TranslationResourceType.ITEM) authorization.requireInventoryRead(principal,store);
            else authorization.require(principal,store,StoreAuthorization.Permission.STORE_READ);
        }
        return true;
    }

    private Map<String,Object> one(String table,long id,String columns,boolean lock) {
        var rows=jdbc.queryForList("SELECT "+columns+" FROM "+table+" WHERE id=?"+(lock ? " FOR UPDATE" : ""),id);
        return rows.isEmpty() ? null : rows.getFirst();
    }
}
