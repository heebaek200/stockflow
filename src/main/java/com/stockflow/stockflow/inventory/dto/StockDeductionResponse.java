package com.stockflow.stockflow.inventory.dto;

import java.time.OffsetDateTime;
import java.util.List;

/** 판매·출고 등록과 판매 이력의 공개 응답을 정의한다. */
public final class StockDeductionResponse {
    private StockDeductionResponse() {}

    /** 저장된 변동 ID와 차감 직후의 현재고 및 버전이다. */
    public record Created(long id, InventoryResponse.Stock stock) {}

    /** 원본 판매 수량·금액과 정정·취소를 반영한 유효 값을 함께 제공한다. */
    public record Sale(long id, OffsetDateTime soldAt, long itemId, long quantity, long amount,
                       long effectiveQuantity, long effectiveAmount, boolean cancelled) {}

    /** 현재 페이지와 필터 조건에 맞는 전체 원본 판매 건수다. */
    public record History(List<Sale> items, long page, long size, long totalElements) {}
}