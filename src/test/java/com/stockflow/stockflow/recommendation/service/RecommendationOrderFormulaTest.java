package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockflow.stockflow.recommendation.enums.SafetyStockBasis;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** REC-001의 매장 이력 선택과 발주 단위 경계를 검증한다. */
class RecommendationOrderFormulaTest {

    /** 최대 정수 자체는 유효하고, 단위 올림으로 최대값을 넘은 결과만 거절한다. */
    @Test
    void rejectsOnlyTheRoundedQuantityOutsideLongRange() {
        assertThat(RecommendationOrderFormula.recommendedQuantity(
                Value.of(1), Value.of(0), Value.of(0), Long.MAX_VALUE, 1)).isEqualTo(Long.MAX_VALUE);
        assertThat(RecommendationOrderFormula.recommendedQuantity(
                Value.of(0), Value.of(0), Value.of(0), Long.MAX_VALUE, 2)).isZero();
        assertThatThrownBy(() -> RecommendationOrderFormula.recommendedQuantity(
                Value.of(1), Value.of(0), Value.of(0), Long.MAX_VALUE, 2))
                .isInstanceOf(ArithmeticException.class);
    }

    @Test
    void requiresBothReceiptAndObservationThresholds() {
        assertThat(RecommendationOrderFormula.useStoreHistory(9, 7)).isFalse();
        assertThat(RecommendationOrderFormula.useStoreHistory(10, 6)).isFalse();
        assertThat(RecommendationOrderFormula.useStoreHistory(10, 7)).isTrue();
    }

    @Test
    void roundsPositiveDemandUpToAnOrderMultiple() {
        BigDecimal coverage = BigDecimal.valueOf(5).multiply(BigDecimal.valueOf(3));
        assertThat(RecommendationOrderFormula.recommendedQuantity(
                coverage, BigDecimal.valueOf(2), BigDecimal.valueOf(2), 1, 12)).isEqualTo(24);
        assertThat(RecommendationOrderFormula.recommendedQuantity(
                new BigDecimal("12.0001"), BigDecimal.ZERO, BigDecimal.ZERO, 1, 12)).isEqualTo(24);
    }

    @Test
    void appliesMinimumOrderOnlyWhenAdditionalDemandIsPositive() {
        assertThat(RecommendationOrderFormula.recommendedQuantity(
                BigDecimal.valueOf(15), BigDecimal.valueOf(2), BigDecimal.valueOf(17), 13, 12)).isZero();
        assertThat(RecommendationOrderFormula.recommendedQuantity(
                BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO, 13, 12)).isEqualTo(24);
    }

    @Test
    void preservesFractionalCoverageAndRoundsOnlyTheFinalOrder() {
        Value coverage = new Value(BigDecimal.valueOf(207), BigDecimal.valueOf(5));
        Value zero = Value.of(0);
        assertThat(RecommendationOrderFormula.recommendedQuantity(coverage, zero, zero, 1, 1)).isEqualTo(42);
        assertThat(RecommendationOrderFormula.recommendedQuantity(coverage, zero, zero, 1, 12)).isEqualTo(48);
        assertThat(RecommendationOrderFormula.recommendedQuantity(coverage, zero, coverage, 13, 12)).isZero();
        assertThat(coverage.numerator()).isEqualByComparingTo(coverage.denominator().multiply(new BigDecimal("41.4")));
    }

    @Test
    void appliesTheConfiguredSafetyStockBasisWithoutRounding() {
        Value daily = new Value(BigDecimal.valueOf(21), BigDecimal.valueOf(2));
        Value leadTime = new Value(BigDecimal.valueOf(51), BigDecimal.valueOf(2));
        assertExact(RecommendationOrderFormula.safetyStock(
                SafetyStockBasis.DAILY_CONSUMPTION_PERCENT, new BigDecimal("0.25"), daily, leadTime), "2.625");
        assertExact(RecommendationOrderFormula.safetyStock(
                SafetyStockBasis.LEAD_TIME_CONSUMPTION_PERCENT, new BigDecimal("0.75"), daily, leadTime), "19.125");
    }

    @Test
    void reportsRisksOnlyWhenDemandOrAnOrderExceedsItsBoundary() {
        Value exactFive = new Value(BigDecimal.valueOf(15), BigDecimal.valueOf(3));
        Value aboveFive = new Value(BigDecimal.valueOf(16), BigDecimal.valueOf(3));
        Value belowFive = new Value(BigDecimal.valueOf(14), BigDecimal.valueOf(3));
        assertThat(RecommendationOrderFormula.hasPreReceiptShortage(5, exactFive)).isFalse();
        assertThat(RecommendationOrderFormula.hasPreReceiptShortage(5, aboveFive)).isTrue();
        assertThat(RecommendationOrderFormula.hasExpiryRisk(5, exactFive)).isFalse();
        assertThat(RecommendationOrderFormula.hasExpiryRisk(5, belowFive)).isTrue();
        assertThat(RecommendationOrderFormula.hasExpiryRisk(5, null)).isFalse();
    }

    private static void assertExact(Value actual, String decimal) {
        assertThat(actual.numerator()).isEqualByComparingTo(actual.denominator().multiply(new BigDecimal(decimal)));
    }
}
