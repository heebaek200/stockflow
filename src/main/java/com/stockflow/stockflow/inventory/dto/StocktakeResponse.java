package com.stockflow.stockflow.inventory.dto;

import com.stockflow.stockflow.inventory.entity.Stocktake;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/** 실사 등록과 이력 조회의 공개 응답을 정의한다. */
public final class StocktakeResponse {
    private StocktakeResponse() {}

    /** 실사 기록 ID와 반영 직후 현재고·버전이다. */
    public record Created(long id, InventoryResponse.Stock stock) {}

    /** 실사 당시 센 수량과 요청에 사용한 시작 버전이다. */
    public record Entry(long id, long itemId, OffsetDateTime countedAt,
                        long countedQuantity, long expectedVersion) {

        /** UTC로 저장한 시각에 UTC 오프셋을 붙이고 공개 필드만 반환한다. */
        public static Entry from(Stocktake stocktake) {
            return new Entry(stocktake.getId(), stocktake.getStockBalance().getItem().getId(),
                    stocktake.getCountedAt().atOffset(ZoneOffset.UTC),
                    stocktake.getCountedQuantity(), stocktake.getExpectedVersion());
        }
    }

    /** 검색 조건에 맞는 현재 페이지와 페이지 적용 전 전체 건수다. */
    public record History(List<Entry> items, long page, long size, long totalElements) {}
}