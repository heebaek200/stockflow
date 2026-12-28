package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.recommendation.dto.RecommendationAiRequest;
import com.stockflow.stockflow.recommendation.dto.RecommendationAiResponse;
import com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart;
import com.stockflow.stockflow.recommendation.enums.RecommendationWarning;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * AI가 선택한 설명 구성 순서에 따라 한국어 설명을 생성한다.
 *
 * 수량, 단위, 출처, 경고는 서버가 확정한 값을 사용한다.
 * AI가 생성한 임의의 문장이나 숫자는 직접 사용하지 않는다.
 */
@Component
@RequiredArgsConstructor
class RecommendationAiExplanationRenderer {

    private final RecommendationAiValidator validator;

    List<RecommendationExplanationPart> parts(RecommendationAiRequest request,RecommendationAiResponse response) {
        if(!validator.isValid(request,response)) return null;
        var parts=new ArrayList<RecommendationExplanationPart>();
        parts.add(RecommendationExplanationPart.RESULT);
        for(var part:response.parts()) if(part!=RecommendationExplanationPart.RESULT) parts.add(part);
        if(request.recommendedQuantity()>0 && !parts.contains(RecommendationExplanationPart.ORDER_RULE)) parts.add(RecommendationExplanationPart.ORDER_RULE);
        return List.copyOf(parts);
    }

    /**
     * AI 응답을 검증하고 사용자에게 표시할 설명을 완성한다.
     * 검증에 실패하면 기존 기본 설명을 사용할 수 있도록 null을 반환한다.
     */
    String render(
            RecommendationAiRequest request,
            RecommendationAiResponse response) {

        // 서버 계산값과 AI 응답이 일치하지 않으면 설명을 폐기한다.
        if (!validator.isValid(request, response)) {
            return null;
        }

        List<String> sentences = new ArrayList<>();

        // 점주가 최종 권장 발주량을 먼저 확인할 수 있도록
        // AI가 반환한 순서와 관계없이 결과를 가장 먼저 표시한다.
        sentences.add(renderPart(request, RecommendationExplanationPart.RESULT));

        // 결과를 제외한 나머지 설명은 AI가 선택한 순서를 유지한다.
        // 이미 추가한 RESULT는 중복 생성하지 않는다.
        for (RecommendationExplanationPart part : response.parts()) {
            if (part != RecommendationExplanationPart.RESULT) {
                sentences.add(renderPart(request, part));
            }
        }

        // 권장 발주량이 양수인데 AI가 발주 조건을 생략한 경우
        // 서버에서 최소 주문량과 발주 단위 설명을 보충한다.
        // 기존 응답에 포함되어 있다면 중복으로 생성하지 않는다.
        if (request.recommendedQuantity() > 0
                && !response.parts().contains(RecommendationExplanationPart.ORDER_RULE)) {
            sentences.add(renderPart(request, RecommendationExplanationPart.ORDER_RULE));
        }

        // 경고는 AI의 선택과 관계없이 서버에서 확정한 내용을 모두 추가한다.
        for (RecommendationWarning warning : request.warnings()) {
            sentences.add(renderWarning(warning));
        }

        // 각 설명 문장을 공백으로 연결하여 최종 설명을 반환한다.
        return String.join(" ", sentences);
    }

    /** 설명 구성 요소별로 서버의 계산 근거를 한국어 문장으로 변환한다. */
    private String renderPart(
            RecommendationAiRequest request,
            RecommendationExplanationPart part) {

        String unit = unitLabel(request.unit());

        return switch (part) {

            // 추천 산정에 사용한 데이터의 출처를 안내한다.
            case SOURCE -> switch (request.sourceType()) {
                case STORE_HISTORY ->
                        "매장의 실제 소비 이력을 기준으로 계산했습니다.";
                case AREA_REFERENCE ->
                        "비교 가능한 상권의 참고 소비량을 기준으로 계산했습니다.";
                case NONE ->
                        throw new IllegalArgumentException(
                                "산출 불가 결과는 설명할 수 없습니다.");
            };

            // 예정 입고일부터 커버 기간 동안 예상되는 전체 소비량이다.
            case DEMAND ->
                    "예정 입고일부터 %d일간 예상 소비량은 %s%s입니다."
                            .formatted(
                                    request.coverageDays(),
                                    formatQuantity(request.expectedCoverageConsumption()),
                                    unit);

            // 입고 전 잔여 예상 소비량까지 반영한 가용재고를 사용한다.
            case AVAILABLE_STOCK ->
                    "입고일 시작 예상 가용재고는 %s%s입니다."
                            .formatted(
                                    formatQuantity(request.expectedAvailableStock()),
                                    unit);

            // 품목별 설정에 따라 서버가 계산한 안전재고다.
            case SAFETY_STOCK ->
                    "수요 변동에 대비한 안전재고는 %s%s입니다."
                            .formatted(
                                    formatQuantity(request.safetyStock()),
                                    unit);

            // 실제 발주가 필요한 경우에만 최소 주문량과 발주 단위를 안내한다.
            case ORDER_RULE ->
                    request.recommendedQuantity() == 0
                            ? "추가 필요량이 없어 최소 주문량을 적용하지 않았습니다."
                            : "최소 주문량 %d%s와 발주 단위 %d%s를 적용했습니다."
                            .formatted(
                                    request.minimumOrderQuantity(),
                                    unit,
                                    request.orderMultiple(),
                                    unit);

            // AI 응답의 수량 대신 서버가 최종 확정한 수량을 표시한다.
            case RESULT ->
                    request.recommendedQuantity() == 0
                            ? "현재 추가 발주가 필요하지 않습니다."
                            : "권장 추가 발주량은 %d%s입니다."
                            .formatted(
                                    request.recommendedQuantity(),
                                    unit);
        };
    }

    /** 서버에서 확정한 경고를 사용자 안내 문장으로 변환한다. */
    private String renderWarning(RecommendationWarning warning) {

        return switch (warning) {

            // 매장 자체 표본이 부족하여 상권 참고량을 사용한 경우다.
            case AREA_ESTIMATE ->
                    "매장 소비 이력이 부족하여 실제 수요와 차이가 있을 수 있습니다.";

            // 예정 입고일 전에 현재고가 부족할 것으로 예상되는 경우다.
            case PRE_RECEIPT_SHORTAGE ->
                    "예정 입고일 전에 재고가 부족할 수 있으므로 입고 일정을 확인해 주세요.";

            // 권장 발주량이 유통기한 내 예상 소비량을 초과하는 경우다.
            case EXPIRY_RISK ->
                    "유통기한 내 예상 소비량을 초과하여 폐기 위험이 있습니다.";
        };
    }

    /** DB와 API에서 사용하는 기준 단위를 사용자 표시 단위로 변환한다. */
    private String unitLabel(InventoryUnit unit) {
        return switch (unit) {
            case EA -> "개";
            case G -> "g";
            case ML -> "mL";
        };
    }

    /**
     * 서버에서 전달한 소수 수량의 불필요한 끝자리 0을 제거한다.
     * 추가 반올림 없이 일반적인 십진수 형태로 표시한다.
     */
    private String formatQuantity(BigDecimal quantity) {
        return quantity.stripTrailingZeros().toPlainString();
    }
}
