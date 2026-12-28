package com.stockflow.stockflow.translation.dto;

import com.stockflow.stockflow.translation.entity.TranslationResourceType;
import java.util.Set;

/** 저장 고유 키이며 원본 접근 권한이나 전송 승인을 부여하지 않는다. */
public record TranslationKey(TranslationResourceType type,long resourceId,String field,long sourceVersion,
                             String language,String policyVersion) {
    public TranslationKey {
        if(type==null || resourceId<=0 || sourceVersion<=0 || !type.allows(field)
                || !Set.of("en","ja","zh-CN").contains(language==null ? "" : language)
                || policyVersion==null || policyVersion.isBlank() || policyVersion.length()>32) {
            throw new IllegalArgumentException("번역 저장 범위가 올바르지 않습니다.");
        }
    }
}
