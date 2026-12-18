package com.stockflow.stockflow.recommendation.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/** 추천 산정 당시의 스냅샷 목록과 페이지 정보를 반환한다. */
public record RecommendationHistoryResponse(
        List<Entry> items,                 // 저장된 추천 이력
        long page,                         // 현재 페이지 번호
        long size,                         // 페이지당 조회 건수
        long totalElements                 // 검색 조건에 해당하는 전체 건수
) {
    /** 기존 결과 필드는 그대로 두고 조회 시점의 품목 표시 정보만 덧붙인다. */
    public record Entry(@JsonUnwrapped RecommendationResponse result, String itemName, OffsetDateTime itemDeletedAt) {
        public static Entry of(RecommendationResponse result, Item item) {
            return new Entry(result, item.getName(), deletedAt(item));
        }
    }

    /** 추천 이력 검색에 사용할 품목 한 페이지다. */
    public record Choices(List<Choice> items, int page, int size, long totalElements) {}

    /** 검색 선택지의 단위는 현재 품목 정보이며 이력의 저장 단위와 다를 수 있다. */
    public record Choice(long itemId, String itemName, InventoryUnit baseUnit, OffsetDateTime itemDeletedAt) {
        public static Choice from(Item item) {
            return new Choice(item.getId(), item.getName(), item.getBaseUnit(), deletedAt(item));
        }
    }

    private static OffsetDateTime deletedAt(Item item) {
        return item.getDeletedAt() == null ? null : item.getDeletedAt().atOffset(ZoneOffset.UTC);
    }
}
