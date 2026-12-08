package com.stockflow.stockflow.inventory.dto;

import java.time.OffsetDateTime;
import java.util.List;

/** 실입고 등록과 조회 API의 응답을 정의한다. */
public final class StockReceiptResponse {
    private StockReceiptResponse() {}

    /** 생성한 입고 ID와 반영 직후의 품목별 현재고다. */
    public record Created(long id, List<InventoryResponse.Stock> stocks) {}

    /** 최초 입고 수량과 정정·취소가 반영된 유효 수량을 함께 반환한다. */
    public record Line(long lineId, long itemId, long quantity, long effectiveQuantity) {}

    /** 입고 한 건과 그 입고에 속한 모든 상세 품목이다. */
    public record Detail(long id, OffsetDateTime receivedAt, boolean cancelled, List<Line> items) {}

    /** 기간·품목 조건으로 조회한 입고 목록과 전체 건수다. */
    public record History(List<Detail> items, long page, long size, long totalElements) {}
}
