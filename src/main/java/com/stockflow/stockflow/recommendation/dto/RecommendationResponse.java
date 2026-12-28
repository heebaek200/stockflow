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
        String aiExplanation, Calculation calculation, String localizedExplanation,String explanationLanguage,boolean explanationFallback,
        @com.fasterxml.jackson.annotation.JsonIgnore List<com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart> explanationParts,
        @com.fasterxml.jackson.annotation.JsonIgnore String explanationTemplateVersion) {

    public RecommendationResponse(Long id,long itemId,OffsetDateTime calculatedAt,LocalDate expectedReceiptOn,String targetMonth,
            Long recommendedQuantity,InventoryUnit unit,RecommendationDataSource sourceType,List<DayTypeDemand> dayTypeDemands,
            List<RecommendationWarning> warnings,String explanation,String aiExplanation,Calculation calculation) {
        this(id,itemId,calculatedAt,expectedReceiptOn,targetMonth,recommendedQuantity,unit,sourceType,dayTypeDemands,warnings,
                explanation,aiExplanation,calculation,null,null,true,null,null);
    }
    public RecommendationResponse withComposition(List<com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart> parts,String version) {
        return new RecommendationResponse(id,itemId,calculatedAt,expectedReceiptOn,targetMonth,recommendedQuantity,unit,sourceType,
                dayTypeDemands,warnings,explanation,aiExplanation,calculation,localizedExplanation,explanationLanguage,explanationFallback,
                parts==null ? null : List.copyOf(parts),version);
    }
    public RecommendationResponse withLocalized(String text,String language,boolean fallback) {
        return new RecommendationResponse(id,itemId,calculatedAt,expectedReceiptOn,targetMonth,recommendedQuantity,unit,sourceType,
                dayTypeDemands,warnings,explanation,aiExplanation,calculation,text,language,fallback,explanationParts,explanationTemplateVersion);
    }

    /**
     * 서버에서 추천 수량과 계산 근거가 확정됐는지 확인한다.
     * 권장 발주량이 0인 경우도 정상적인 추천 결과로 처리한다.
     */
    public boolean eligibleForAiExplanation() {
        return id != null
                && recommendedQuantity != null
                && calculation != null
                && sourceType != null
                && sourceType != RecommendationDataSource.NONE;
    }

    /**
     * 서버에서 확정한 추천 결과를 유지하고 AI 설명만 추가한다.
     * 추천 수량, 계산 근거, 출처 및 경고는 변경하지 않는다.
     */
    public RecommendationResponse withAiExplanation(String value) {
        return new RecommendationResponse(
                id,
                itemId,
                calculatedAt,
                expectedReceiptOn,
                targetMonth,
                recommendedQuantity,
                unit,
                sourceType,
                dayTypeDemands,
                warnings,
                explanation,
                value,
                calculation,localizedExplanation,explanationLanguage,explanationFallback,explanationParts,explanationTemplateVersion);
    }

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
