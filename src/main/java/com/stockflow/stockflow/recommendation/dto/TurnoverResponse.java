package com.stockflow.stockflow.recommendation.dto;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.recommendation.enums.TurnoverTemplate;
import java.math.BigDecimal;

/** 회전율 지표와 품목별 설정의 응답 계약이다. */
public final class TurnoverResponse {
    private TurnoverResponse() {}
    public record Metrics(long itemId, InventoryUnit unit, BigDecimal turnover, String unavailableReason, BigDecimal numerator,
                          BigDecimal averageClosingStock, long netSales, long consumptionIssues) {}
    public record Settings(TurnoverTemplate templateCode, String customFormula) {}
}
