package com.stockflow.stockflow.recommendation.service;

import static com.stockflow.stockflow.inventory.enums.InventoryUnit.EA;
import static com.stockflow.stockflow.recommendation.enums.RecommendationDataSource.STORE_HISTORY;
import static com.stockflow.stockflow.recommendation.enums.RecommendationWarning.EXPIRY_RISK;
import static com.stockflow.stockflow.recommendation.enums.RecommendationWarning.PRE_RECEIPT_SHORTAGE;
import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.recommendation.dto.RecommendationAiRequest;
import com.stockflow.stockflow.recommendation.dto.RecommendationAiResponse;
import com.stockflow.stockflow.recommendation.enums.RecommendationDataSource;
import com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart;
import com.stockflow.stockflow.recommendation.enums.RecommendationWarning;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** 모델은 근거의 순서만 선택하며 서버에서 확정한 값은 바꿀 수 없다. */
class RecommendationAiValidatorTest {
    private static final List<RecommendationExplanationPart> PARTS =
            List.of(RecommendationExplanationPart.values());
    private static final List<RecommendationWarning> WARNINGS = List.of(PRE_RECEIPT_SHORTAGE, EXPIRY_RISK);
    private final RecommendationAiValidator validator = new RecommendationAiValidator();
    private final RecommendationAiRequest request = new RecommendationAiRequest(
            24, EA, STORE_HISTORY, 2, BigDecimal.valueOf(15), BigDecimal.ZERO,
            BigDecimal.valueOf(2), (short) 3, 1, 12, WARNINGS);

    @Test
    void acceptsReorderedPartsAndWarningsWithoutMutatingServerFacts() {
        RecommendationAiResponse response = new RecommendationAiResponse(
                24L, EA, STORE_HISTORY, WARNINGS.reversed(), PARTS.reversed());
        assertThat(validator.isValid(request, response)).isTrue();
        assertThat(request.warnings()).containsExactly(PRE_RECEIPT_SHORTAGE, EXPIRY_RISK);
    }

    @Test
    void distinguishesZeroFromMissingQuantity() {
        RecommendationAiRequest zero = new RecommendationAiRequest(0, EA, STORE_HISTORY, 17,
                BigDecimal.valueOf(15), BigDecimal.valueOf(17), BigDecimal.valueOf(2),
                (short) 3, 1, 12, List.of());
        assertThat(validator.isValid(zero, new RecommendationAiResponse(
                0L, EA, STORE_HISTORY, List.of(), PARTS))).isTrue();
        assertThat(validator.isValid(zero, new RecommendationAiResponse(
                null, EA, STORE_HISTORY, List.of(), PARTS))).isFalse();
    }

    @Test
    void rejectsChangedQuantityUnitOrSource() {
        assertThat(validator.isValid(request, new RecommendationAiResponse(
                36L, EA, STORE_HISTORY, WARNINGS, PARTS))).isFalse();
        assertThat(validator.isValid(request, new RecommendationAiResponse(
                24L, InventoryUnit.G, STORE_HISTORY, WARNINGS, PARTS))).isFalse();
        assertThat(validator.isValid(request, new RecommendationAiResponse(
                24L, EA, RecommendationDataSource.AREA_REFERENCE, WARNINGS, PARTS))).isFalse();
    }

    @Test
    void rejectsMissingFieldsAndEmptyParts() {
        assertThat(validator.isValid(request, null)).isFalse();
        assertThat(validator.isValid(request, new RecommendationAiResponse(
                24L, null, STORE_HISTORY, WARNINGS, PARTS))).isFalse();
        assertThat(validator.isValid(request, new RecommendationAiResponse(
                24L, EA, null, WARNINGS, PARTS))).isFalse();
        assertThat(validator.isValid(request, new RecommendationAiResponse(
                24L, EA, STORE_HISTORY, null, PARTS))).isFalse();
        assertThat(validator.isValid(request, new RecommendationAiResponse(
                24L, EA, STORE_HISTORY, WARNINGS, null))).isFalse();
        assertThat(validator.isValid(request, new RecommendationAiResponse(
                24L, EA, STORE_HISTORY, WARNINGS, List.of()))).isFalse();
    }

    @Test
    void rejectsMissingInventedAndDuplicateWarnings() {
        for (List<RecommendationWarning> invalid : List.of(
                List.of(EXPIRY_RISK),
                List.of(EXPIRY_RISK, RecommendationWarning.AREA_ESTIMATE),
                List.of(EXPIRY_RISK, EXPIRY_RISK),
                List.of(EXPIRY_RISK, PRE_RECEIPT_SHORTAGE, EXPIRY_RISK))) {
            assertThat(validator.isValid(request, new RecommendationAiResponse(
                    24L, EA, STORE_HISTORY, invalid, PARTS))).as("경고 %s", invalid).isFalse();
        }
    }

    /** 발주 단위 안내만 생략 가능하며 선택 항목도 중복할 수 없다. */
    @ParameterizedTest
    @EnumSource(RecommendationExplanationPart.class)
    void checksEachMissingOrRepeatedPart(RecommendationExplanationPart part) {
        List<RecommendationExplanationPart> parts = new ArrayList<>(PARTS);
        parts.remove(part);
        assertThat(validator.isValid(request, new RecommendationAiResponse(
                24L, EA, STORE_HISTORY, WARNINGS, parts)))
                .isEqualTo(part == RecommendationExplanationPart.ORDER_RULE);
        parts.add(part);
        parts.add(part);
        assertThat(validator.isValid(request, new RecommendationAiResponse(
                24L, EA, STORE_HISTORY, WARNINGS, parts))).isFalse();
    }
}
