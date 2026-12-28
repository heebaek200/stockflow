package com.stockflow.stockflow.translation.dto;

import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow._core.validation.JsonInput;
import com.stockflow.stockflow.translation.entity.TranslationResourceType;
import java.util.*;
import tools.jackson.databind.JsonNode;

/** 원문이나 승인 플래그는 입력으로 받지 않는다. */
public record TranslationRequest(String targetLanguage,List<Target> targets) {
    public record Target(TranslationResourceType type,long id,long version,List<String> fields,Long storeId,Long postId) {}
    public static TranslationRequest parse(JsonNode body) {
        JsonInput.requireAllowedFields(body,Set.of("targetLanguage","targets"));
        String language=JsonInput.requiredText(body.get("targetLanguage"),"targetLanguage","언어를 선택해 주세요.");
        if(language.isBlank()) throw new InvalidFieldException("targetLanguage",FieldErrorCode.REQUIRED,"언어를 선택해 주세요.");
        if(!Set.of("en","ja","zh-CN").contains(language)) invalid("targetLanguage");
        var targets=JsonInput.requiredArray(body.get("targets"),"targets","번역 대상을 선택해 주세요.");
        if(targets.isEmpty()) invalid("targets");
        List<Target> result=new ArrayList<>();
        for(var target:targets) {
            JsonInput.requireAllowedFields(target,Set.of("resourceType","resourceId","sourceVersion","fields","storeId","postId"));
            String raw=JsonInput.requiredText(target.get("resourceType"),"resourceType","대상 유형을 선택해 주세요.");
            TranslationResourceType type;
            try { type=TranslationResourceType.valueOf(raw); } catch(IllegalArgumentException error) { invalid("resourceType"); return null; }
            long id=JsonInput.integer(target.get("resourceId"),"resourceId",1);
            long version=JsonInput.integer(target.get("sourceVersion"),"sourceVersion",1);
            var fields=JsonInput.requiredArray(target.get("fields"),"fields","번역 필드를 선택해 주세요.");
            LinkedHashSet<String> selected=new LinkedHashSet<>();
            if(fields.isEmpty()) invalid("fields");
            for(var field:fields) {
                String name=JsonInput.requiredText(field,"fields","번역 필드를 선택해 주세요.");
                if(!type.allows(name) || !selected.add(name)) invalid("fields");
            }
            boolean store=!type.ownerBoard(), comment=type.parentTable()!=null;
            if((!store && target.has("storeId")) || (!comment && target.has("postId"))) throw new BusinessException(ErrorCode.INVALID_REQUEST);
            result.add(new Target(type,id,version,List.copyOf(selected),store ? JsonInput.integer(target.get("storeId"),"storeId",1) : null,
                    comment ? JsonInput.integer(target.get("postId"),"postId",1) : null));
        }
        return new TranslationRequest(language,List.copyOf(result));
    }
    private static void invalid(String field) { throw new InvalidFieldException(field,FieldErrorCode.INVALID_VALUE,"번역 요청값을 확인해 주세요."); }
}
