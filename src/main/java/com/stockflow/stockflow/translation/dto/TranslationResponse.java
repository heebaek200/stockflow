package com.stockflow.stockflow.translation.dto;

import com.stockflow.stockflow.translation.entity.TranslationResourceType;
import java.util.List;

public record TranslationResponse(List<Item> items) {
    public record Item(TranslationResourceType resourceType,long resourceId,String field,long sourceVersion,
                       String targetLanguage,Long translationId,String status,String translatedText,String reasonCode) {}
}
