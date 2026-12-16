package com.stockflow.stockflow.recommendation.dto;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.recommendation.enums.RecommendationDataSource;
import com.stockflow.stockflow.recommendation.enums.RecommendationWarning;
import java.math.BigDecimal;
import java.util.List;

/**
 * AI에 전달할 발주 추천 계산 근거를 관리한다.
 *
 * 서버가 계산한 수량과 설명에 필요한 값만 포함한다.
 * 점주·점포·품목 식별자와 사용자 입력 문자열은 전달하지 않는다.
 */
public record RecommendationAiRequest(
        long recommendedQuantity,
        InventoryUnit unit,
        RecommendationDataSource sourceType,
        long currentStock,
        BigDecimal expectedCoverageConsumption,
        BigDecimal expectedAvailableStock,
        BigDecimal safetyStock,
        short coverageDays,
        long minimumOrderQuantity,
        long orderMultiple,
        List<RecommendationWarning> warnings
) {

    /** 외부에서 경고 목록을 변경하지 못하도록 복사한다. */
    public RecommendationAiRequest {
        warnings = List.copyOf(warnings);
    }

    /**
     * 서버에서 확정한 추천 결과를 AI 설명 요청으로 변환한다.
     * 산출 불가 결과는 AI 설명 생성 대상에서 제외한다.
     */
    public static RecommendationAiRequest from(
            RecommendationResponse recommendation) {

        // 산정 근거가 없으면 AI가 임의로 수량을 추론하지 못하게 한다.
        if (!recommendation.eligibleForAiExplanation()) {
            throw new IllegalArgumentException(
                    "산출된 추천 결과만 AI 설명을 생성할 수 있습니다.");
        }

        // 추천 실행 당시 저장된 계산 근거를 사용한다.
        // 현재 설정을 다시 조회하면 당시 추천 결과와 달라질 수 있다.
        RecommendationResponse.Calculation calculation =
                recommendation.calculation();

        return new RecommendationAiRequest(
                recommendation.recommendedQuantity(),
                recommendation.unit(),
                recommendation.sourceType(),
                calculation.currentStock(),
                calculation.expectedCoverageConsumption(),
                calculation.expectedAvailableStock(),
                calculation.safetyStock(),
                calculation.settings().coverageDays(),
                calculation.settings().minimumOrderQuantity(),
                calculation.settings().orderMultiple(),
                recommendation.warnings());
    }
}