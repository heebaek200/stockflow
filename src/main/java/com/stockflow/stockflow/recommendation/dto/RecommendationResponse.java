package com.stockflow.stockflow.recommendation.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.stockflow.stockflow.inventory.enums.BusinessDayType;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.recommendation.enums.RecommendationDataSource;
import com.stockflow.stockflow.recommendation.enums.RecommendationWarning;
import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService.Settings;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;

/** 다음 달 수요, 권장량과 계산 근거를 반환한다. */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record RecommendationResponse(
        Long id, long itemId, OffsetDateTime calculatedAt, LocalDate expectedReceiptOn,
        String targetMonth, Long recommendedQuantity, InventoryUnit unit, RecommendationDataSource sourceType,
        List<DayTypeDemand> dayTypeDemands, List<RecommendationWarning> warnings, String explanation,
        String aiExplanation, Calculation calculation) {

    /** 근거가 부족할 때는 수량 없이 사유를 반환한다. */
    public static RecommendationResponse unavailable(
            long itemId, OffsetDateTime calculatedAt, LocalDate expectedReceiptOn, YearMonth targetMonth,
            InventoryUnit unit, String explanation) {
        return new RecommendationResponse(
                null, itemId, calculatedAt, expectedReceiptOn, targetMonth.toString(),
                null, unit, RecommendationDataSource.NONE, List.of(), List.of(), explanation, null, null);
    }

    /** 다음 달의 날짜 유형별 예상 소모량 합계다. */
    public record DayTypeDemand(BusinessDayType dayType, BigDecimal estimatedQuantity) {}

    /** 산정 당시의 재고·표본 수·품목 설정과 출처를 보존한다. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Calculation(
            long currentStock, BigDecimal expectedCoverageConsumption, BigDecimal expectedAvailableStock,
            BigDecimal safetyStock, long observedDays, long receiptCount, Settings settings, String sourceKey) {}
}