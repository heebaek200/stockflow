package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow.inventory.enums.BusinessDayType;
import com.stockflow.stockflow.recommendation.entity.AreaUsageReference;
import com.stockflow.stockflow.recommendation.enums.RecommendationSource;
import com.stockflow.stockflow.recommendation.service.RecommendationDailyDemand.Average;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** 일별 예측을 다음 달 수요와 입고일 기준 발주 산식에 각각 연결해 검증한다. */
class RecommendationForecastTest {

    @Test
    void usesTwoMatchingMondaysAndFallsBackToOverallForTuesday() {
        RecommendationCalendar calendar = new RecommendationCalendar(Set.of(), List.of());
        RecommendationForecast forecast = RecommendationForecast.fromDailyHistory(Map.of(
                LocalDate.of(2026, 12, 7), BigDecimal.valueOf(6),
                LocalDate.of(2026, 12, 14), BigDecimal.valueOf(12),
                LocalDate.of(2026, 12, 15), BigDecimal.ZERO),
                day -> calendar.pattern(day).orElseThrow());

        // 월요일은 두 표본 평균 9, 화요일은 확인된 0까지 포함한 전체 평균 6이다.
        LocalDate monday = LocalDate.of(2026, 12, 21);
        assertExact(forecast.dailyDemand(monday), "9");
        assertExact(forecast.dailyDemand(monday.plusDays(1)), "6");
        assertExact(forecast.coverageDemand(monday, 2), "15");
        assertThat(forecast.source()).isEqualTo(RecommendationSource.STORE_HISTORY);
        assertThat(forecast.sourceKey()).isNull();
    }

    @Test
    void separatesJanuaryPlanFromThreeDaysOfCoverageAcrossNewYear() {
        RecommendationForecast forecast = areaForecast("5");
        LocalDate arrival = LocalDate.of(2026, 12, 31);
        RecommendationCalendar calendar = new RecommendationCalendar(
                Set.of(LocalDate.of(2027, 1, 1)), List.of());
        Map<BusinessDayType, Value> january = forecast.nextMonthDemand(arrival.minusDays(2), calendar);
        assertExact(january.get(BusinessDayType.PUBLIC_HOLIDAY), "5");
        assertExact(january.get(BusinessDayType.WEEKEND), "50");
        assertExact(january.get(BusinessDayType.WEEKDAY), "100");

        // 다음 달 155개 대신 입고일부터 3일간의 15개만 발주 계산에 사용한다.
        Value coverage = forecast.coverageDemand(arrival, 3);
        assertExact(coverage, "15");
        assertThat(RecommendationOrderFormula.recommendedQuantity(
                coverage, Value.of(2), Value.of(2), 1, 12)).isEqualTo(24);
        assertThat(RecommendationOrderFormula.recommendedQuantity(
                coverage, Value.of(2), Value.of(17), 12, 12)).isZero();
        assertExact(forecast.periodDemand(arrival, 0), "0");
        assertExact(forecast.periodDemand(arrival, 7), "35");
    }

    @Test
    void roundsOnlyTheFinalOrderAfterMonthlyWeighting() {
        RecommendationForecast forecast = RecommendationForecast.fromMonthlyHistory(Map.of(
                YearMonth.of(2024, 2), new Average(BigDecimal.valueOf(30), 2),
                YearMonth.of(2024, 3), new Average(BigDecimal.valueOf(18), 3)));
        Value coverage = forecast.coverageDemand(LocalDate.of(2024, 4, 2), 4);
        assertExact(coverage, "41.4");
        assertThat(RecommendationOrderFormula.recommendedQuantity(
                coverage, Value.of(0), Value.of(0), 1, 1)).isEqualTo(42);
        assertThat(RecommendationOrderFormula.recommendedQuantity(
                coverage, Value.of(0), Value.of(0), 1, 12)).isEqualTo(48);
    }

    @Test
    void keepsAreaSourceAndOriginalUsageWithoutExtraLossAdjustment() {
        RecommendationForecast forecast = areaForecast("3304.8000");
        assertThat(forecast.source()).isEqualTo(RecommendationSource.AREA_REFERENCE);
        assertThat(forecast.sourceKey()).isEqualTo("TEST_SOURCE");
        assertExact(forecast.coverageDemand(LocalDate.of(2026, 12, 30), 3), "9914.4");
    }

    private RecommendationForecast areaForecast(String daily) {
        AreaUsageReference reference = mock(AreaUsageReference.class);
        when(reference.getAverageDailyUsage()).thenReturn(new BigDecimal(daily));
        when(reference.getSourceKey()).thenReturn("TEST_SOURCE");
        return RecommendationForecast.fromAreaReference(reference);
    }

    /** 표시용 반올림을 거치지 않고 분모를 곱해 원래 수량을 비교한다. */
    private void assertExact(Value actual, String expected) {
        assertThat(actual.numerator()).isEqualByComparingTo(actual.denominator().multiply(new BigDecimal(expected)));
    }
}
