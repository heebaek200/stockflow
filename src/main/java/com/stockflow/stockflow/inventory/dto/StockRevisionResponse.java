package com.stockflow.stockflow.inventory.dto;

import java.util.List;

/** 입고·판매 정정 및 취소의 공통 응답을 정의한다. */
public final class StockRevisionResponse {
    private StockRevisionResponse() {}

    /** 이번 요청이 추가한 변동 ID와 반영 직후 품목별 현재고·버전이다. */
    public record Applied(List<Long> movementIds, List<InventoryResponse.Stock> stocks) {}
}