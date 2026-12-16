package com.stockflow.stockflow.recommendation.service;

import static com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart.AVAILABLE_STOCK;
import static com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart.DEMAND;
import static com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart.ORDER_RULE;
import static com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart.RESULT;
import static com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart.SAFETY_STOCK;
import static com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart.SOURCE;
import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.recommendation.dto.RecommendationAiRequest;
import com.stockflow.stockflow.recommendation.dto.RecommendationAiResponse;
import com.stockflow.stockflow.recommendation.enums.RecommendationDataSource;
import com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart;
import com.stockflow.stockflow.recommendation.enums.RecommendationWarning;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 모델은 문장 순서를 정하고 수치·출처·경고는 서버가 채우는지 확인한다. */
class RecommendationAiExplanationRendererTest {
    private final RecommendationAiExplanationRenderer renderer =
            new RecommendationAiExplanationRenderer(new RecommendationAiValidator());
    private static final List<RecommendationExplanationPart> PARTS =
            List.of(RESULT, SOURCE, DEMAND, AVAILABLE_STOCK, SAFETY_STOCK, ORDER_RULE);

    @ParameterizedTest
    @CsvSource({"EA,개", "G,g", "ML,mL"})
    void preservesOrderAndFormatsServerQuantities(InventoryUnit unit, String label) {
        RecommendationAiRequest request = new RecommendationAiRequest(
                24, unit, RecommendationDataSource.STORE_HISTORY, 8, new BigDecimal("15.1250"),
                new BigDecimal("2.0000"), new BigDecimal("2.0100"), (short) 3, 1, 12, List.of());
        assertThat(renderer.render(request, response(request, PARTS)))
                .containsSubsequence("권장 추가 발주량은 24" + label, "매장의 실제 소비 이력",
                        "3일간 예상 소비량은 15.125" + label, "예상 가용재고는 2" + label,
                        "안전재고는 2.01" + label, "최소 주문량 1" + label, "발주 단위 12" + label)
                .containsOnlyOnce("발주 단위")
                .doesNotContain("폐기 위험", "부족할 수", "상권");
    }

    @Test
    void appendsAllWarningsOnceInServerOrderEvenWhenModelReordersThem() {
        RecommendationAiRequest request = new RecommendationAiRequest(
                24, InventoryUnit.G, RecommendationDataSource.AREA_REFERENCE, 2, BigDecimal.TEN,
                BigDecimal.ZERO, BigDecimal.ONE, (short) 3, 24, 12,
                List.of(RecommendationWarning.AREA_ESTIMATE, RecommendationWarning.PRE_RECEIPT_SHORTAGE,
                        RecommendationWarning.EXPIRY_RISK));
        String text = renderer.render(request, response(request,
                List.of(SOURCE, DEMAND, AVAILABLE_STOCK, SAFETY_STOCK, RESULT)));
        assertThat(text).startsWith("권장 추가 발주량은 24g입니다.")
                .containsSubsequence("상권의 참고 소비량", "최소 주문량 24g", "발주 단위 12g",
                        "실제 수요와", "입고일 전에", "폐기 위험")
                .containsOnlyOnce("실제 수요와").containsOnlyOnce("입고일 전에").containsOnlyOnce("폐기 위험")
                .containsOnlyOnce("권장 추가 발주량").containsOnlyOnce("발주 단위");
    }

    @Test
    void keepsZeroAsAValidRecommendationAndRejectsInventedOrder() {
        RecommendationAiRequest request = new RecommendationAiRequest(
                0, InventoryUnit.EA, RecommendationDataSource.STORE_HISTORY, 17, BigDecimal.valueOf(15),
                BigDecimal.valueOf(17), BigDecimal.valueOf(2), (short) 3, 1, 12, List.of());
        assertThat(renderer.render(request, response(request, PARTS)))
                .contains("추가 발주가 필요하지 않습니다", "최소 주문량을 적용하지 않았습니다")
                .doesNotContain("12개");
        // 0개에서 모델이 발주 조건을 생략했다면 서버도 그 문장을 추가하지 않는다.
        assertThat(renderer.render(request, response(request, PARTS.subList(0, 5))))
                .startsWith("현재 추가 발주가 필요하지 않습니다.")
                .doesNotContain("최소 주문량", "발주 단위");
        assertThat(renderer.render(request, null)).isNull();
        assertThat(renderer.render(request, new RecommendationAiResponse(
                36L, request.unit(), request.sourceType(), List.of(), PARTS))).isNull();
        assertThat(renderer.render(request, response(request, List.of(RESULT)))).isNull();
    }

    private RecommendationAiResponse response(
            RecommendationAiRequest request, List<RecommendationExplanationPart> parts) {
        return new RecommendationAiResponse(request.recommendedQuantity(), request.unit(),
                request.sourceType(), request.warnings().reversed(), parts);
    }
}
