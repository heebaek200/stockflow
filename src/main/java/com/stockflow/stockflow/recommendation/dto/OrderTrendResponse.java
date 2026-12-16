package com.stockflow.stockflow.recommendation.dto;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import java.util.List;

/**
 * 품목별 월별 실제 발주량 조회 응답이다.
 * 실입고량과 추천 발주량은 포함하지 않는다.
 */
public record OrderTrendResponse(
        long itemId,
        InventoryUnit unit,
        List<ActualOrder> actualOrders) {

    /**
     * 한국 업무 월별 실제 발주 수량이다.
     * 발주 기록이 없는 월도 수량 0으로 반환한다.
     */
    public record ActualOrder(
            String month,   // 한국 업무 월(YYYY-MM)
            long quantity   // 해당 월의 활성 발주 수량 합계
    ) {}
}