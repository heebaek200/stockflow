package com.stockflow.stockflow.recommendation.dto;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.recommendation.enums.RecommendationDataSource;
import com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart;
import com.stockflow.stockflow.recommendation.enums.RecommendationWarning;
import java.util.List;

/**
 * Spring AI가 선택한 추천 설명 구성과 검증용 계산값을 받는다.
 *
 * AI는 설명 구성 요소의 순서를 선택한다.
 * 실제 수량과 설명 문장은 서버에서 확정한다.
 */
public record RecommendationAiResponse(
        Long recommendedQuantity,
        InventoryUnit unit,
        RecommendationDataSource sourceType,
        List<RecommendationWarning> warnings,
        List<RecommendationExplanationPart> parts
) {

    /** AI 응답을 받은 이후 목록이 변경되지 않도록 복사한다. */
    public RecommendationAiResponse {

        // 누락된 필드는 검증 단계에서 거절할 수 있도록 null을 유지한다.
        if (warnings != null) {
            warnings = List.copyOf(warnings);
        }

        if (parts != null) {
            parts = List.copyOf(parts);
        }
    }
}