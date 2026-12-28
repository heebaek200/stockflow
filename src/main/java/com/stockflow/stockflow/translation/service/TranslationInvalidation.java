package com.stockflow.stockflow.translation.service;

import com.stockflow.stockflow.translation.entity.TranslationResourceType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 원문을 변경하는 업무 트랜잭션에 반드시 참여하여 모든 언어·필드·정책 버전을 무효화한다. */
@Component
@Transactional(propagation=Propagation.MANDATORY)
public class TranslationInvalidation {
    private final JdbcTemplate jdbc;
    public TranslationInvalidation(JdbcTemplate jdbc) { this.jdbc=jdbc; }

    public void invalidate(TranslationResourceType type,long id) {
        jdbc.update("""
                UPDATE translation_entry SET status='INVALID',
                  invalidated_at=COALESCE(invalidated_at,UTC_TIMESTAMP(6)), updated_at=UTC_TIMESTAMP(6)
                WHERE resource_type=? AND resource_id=? AND invalidated_at IS NULL
                """,type.name(),id);
    }

    public void invalidatePost(TranslationResourceType postType,long id) {
        TranslationResourceType child=switch(postType) {
            case OWNER_POST -> TranslationResourceType.OWNER_COMMENT;
            case HANDOVER_POST -> TranslationResourceType.HANDOVER_COMMENT;
            default -> throw new IllegalArgumentException("게시글 유형이 필요합니다.");
        };
        invalidate(postType,id);
        jdbc.update("UPDATE translation_entry SET status='INVALID', invalidated_at=COALESCE(invalidated_at,UTC_TIMESTAMP(6)), "
                +"updated_at=UTC_TIMESTAMP(6) WHERE resource_type=? AND resource_id IN "
                +"(SELECT id FROM "+child.table()+" WHERE "+child.parentColumn()+"=?) AND invalidated_at IS NULL",
                child.name(),id);
    }
}
