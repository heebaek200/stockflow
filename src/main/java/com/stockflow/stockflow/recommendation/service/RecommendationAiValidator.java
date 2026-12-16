package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.recommendation.dto.RecommendationAiRequest;
import com.stockflow.stockflow.recommendation.dto.RecommendationAiResponse;
import com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * AI가 반환한 추천 설명 구성을 서버의 확정값과 비교한다.
 *
 * 검증에 실패한 AI 응답은 저장하거나 사용자에게 표시하지 않는다.
 * 기존 추천 수량과 기본 설명은 그대로 유지한다.
 */
@Component
class RecommendationAiValidator {

    // 설명에서 반드시 제공해야 하는 기본 산정 근거다.
    private static final Set<RecommendationExplanationPart> REQUIRED_PARTS =
            Set.of(
                    RecommendationExplanationPart.SOURCE,
                    RecommendationExplanationPart.DEMAND,
                    RecommendationExplanationPart.AVAILABLE_STOCK,
                    RecommendationExplanationPart.SAFETY_STOCK,
                    RecommendationExplanationPart.RESULT);

    /** AI 응답이 서버 계산값 및 설명 구성 기준과 일치하는지 검사한다. */
    boolean isValid(
            RecommendationAiRequest request,
            RecommendationAiResponse response) {

        // 외부 호출 결과가 없거나 필수 필드가 누락되면 거절한다.
        if (response == null
                || response.recommendedQuantity() == null
                || response.unit() == null
                || response.sourceType() == null
                || response.warnings() == null
                || response.parts() == null) {
            return false;
        }

        // AI가 서버에서 확정한 권장 발주량을 변경했는지 확인한다.
        // Long을 기본형으로 변환하여 실제 숫자값을 비교한다.
        if (response.recommendedQuantity().longValue()
                != request.recommendedQuantity()) {
            return false;
        }

        // 기준 단위 및 추천 데이터 출처가 변경되면 거절한다.
        if (response.unit() != request.unit()
                || response.sourceType() != request.sourceType()) {
            return false;
        }

        // 기존 경고의 누락, 임의 추가, 중복 여부를 검사한다.
        // 경고의 순서는 달라도 동일한 구성이라면 허용한다.
        if (response.warnings().size() != request.warnings().size()
                || !new HashSet<>(response.warnings())
                .equals(new HashSet<>(request.warnings()))) {
            return false;
        }

        return validParts(response.parts());
    }

    /** 필수 설명 구성의 누락과 중복을 검사한다. */
    private boolean validParts(
            List<RecommendationExplanationPart> parts) {

        // 설명할 내용이 없는 응답은 사용할 수 없다.
        if (parts.isEmpty()) {
            return false;
        }

        // EnumSet은 동일한 열거형 값을 한 번만 보관한다.
        Set<RecommendationExplanationPart> uniqueParts =
                EnumSet.copyOf(parts);

        // 동일한 설명 항목을 반복하도록 요청한 응답은 거절한다.
        if (uniqueParts.size() != parts.size()) {
            return false;
        }

        // 데이터 출처와 수요, 가용재고, 안전재고,
        // 최종 권장 발주량이 모두 포함되어야 한다.
        return uniqueParts.containsAll(REQUIRED_PARTS);
    }
}