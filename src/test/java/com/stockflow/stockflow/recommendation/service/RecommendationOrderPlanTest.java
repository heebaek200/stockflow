package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow.recommendation.entity.AreaUsageReference;
import com.stockflow.stockflow.recommendation.enums.ForecastBasis;
import com.stockflow.stockflow.recommendation.enums.RecommendationWarning;
import com.stockflow.stockflow.recommendation.enums.SafetyStockBasis;
import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService.Settings;
import com.stockflow.stockflow.recommendation.service.RecommendationOrderPlan.Consumption;
import com.stockflow.stockflow.recommendation.service.RecommendationOrderPlan.Result;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 수요와 품목 설정을 연결해 발주량, 안전재고 및 경고의 경계를 확인한다. */
class RecommendationOrderPlanTest {
    private static final LocalDate ARRIVAL = LocalDate.of(2026, 12, 31);

    @Test
    void sameDayArrivalKeepsCurrentStockAndSkipsUnusedPeriods() {
        Consumption input = Consumption.from(storeForecast(), dailySettings(null, 1), 7,
                ARRIVAL, ARRIVAL, null, Value.of(5));
        assertThat(input.beforeReceiptConsumption().isZero()).isTrue();
        assertThat(input.availableStock().display()).isEqualByComparingTo("7");
        assertThat(input.shelfLifeConsumption()).isNull();
        assertThat(input.leadTimeConsumption()).isNull();
    }

    @Test
    void includesLeapDayAndSeparatesArrivalFromPriorDemand() {
        LocalDate arrival = LocalDate.of(2028, 3, 1);
        RecommendationCalendar calendar = new RecommendationCalendar(Set.of(), List.of());
        // 2월 화요일과 3월 수요일을 구분해 시작일이 하루 밀리는 오류도 검출한다.
        RecommendationForecast forecast = RecommendationForecast.fromDailyHistory(Map.of(
                LocalDate.of(2028, 2, 15), BigDecimal.valueOf(2),
                LocalDate.of(2028, 2, 22), BigDecimal.valueOf(2),
                LocalDate.of(2028, 2, 21), BigDecimal.valueOf(8)),
                date -> calendar.pattern(date).orElseThrow());
        Settings settings = new Settings((short) 28, (short) 3, (short) 1, (short) 2,
                ForecastBasis.DAILY_AVERAGE, SafetyStockBasis.LEAD_TIME_CONSUMPTION_PERCENT,
                new BigDecimal("0.75"), 1, 1);
        Consumption input = Consumption.from(forecast, settings, 5, arrival,
                arrival.minusDays(2), arrival.minusDays(1), Value.of(4));
        // 2월 28일 전체 평균 4 + 29일 화요일 평균 2. 3월 1일부터는 전체 평균 4다.
        assertThat(input.beforeReceiptConsumption().display()).isEqualByComparingTo("6");
        assertThat(input.availableStock().isZero()).isTrue();
        assertThat(input.leadTimeConsumption().display()).isEqualByComparingTo("2");
        assertThat(input.shelfLifeConsumption().display()).isEqualByComparingTo("8");
        Result plan = RecommendationOrderPlan.calculate(forecast, settings, arrival, 5, input);
        assertThat(plan.safetyStock().display()).isEqualByComparingTo("1.5");
        assertThat(plan.recommendedQuantity()).isEqualTo(14);
        assertThat(plan.warnings()).containsExactlyInAnyOrder(
                RecommendationWarning.PRE_RECEIPT_SHORTAGE, RecommendationWarning.EXPIRY_RISK);
    }

    @Test
    void zeroLeadTimeProducesZeroSafetyStockAcrossYearEnd() {
        Settings settings = new Settings((short) 28, (short) 3, (short) 0, null,
                ForecastBasis.DAILY_AVERAGE, SafetyStockBasis.LEAD_TIME_CONSUMPTION_PERCENT,
                new BigDecimal("0.75"), 1, 1);
        RecommendationForecast forecast = storeForecast();
        LocalDate arrival = ARRIVAL.plusDays(1);
        Consumption input = Consumption.from(forecast, settings, 5, arrival, ARRIVAL, ARRIVAL, Value.of(5));
        assertThat(input.leadTimeConsumption().isZero()).isTrue();
        Result plan = RecommendationOrderPlan.calculate(forecast, settings, arrival, 5, input);
        assertThat(plan.availableStock().isZero()).isTrue();
        assertThat(plan.safetyStock().isZero()).isTrue();
        assertThat(plan.warnings()).isEmpty();
    }

    @Test
    void rejectsReversedDatesInsteadOfAssumingZeroConsumption() {
        assertThatThrownBy(() -> Consumption.from(storeForecast(), dailySettings(null, 1), 1,
                ARRIVAL, ARRIVAL.plusDays(1), null, Value.of(5)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({"1, 2, 0, 12, true", "2, 2, 0, 12, false", "3, 2, 1, 11, false"})
    void separatesShortageFromAvailableStock(long stock, long before, long expectedAvailable,
                                             long expectedOrder, boolean shortage) {
        // 커버 수요 10 + 안전재고 2. 발주 단위를 1로 두어 부족분 1개가 이월되면 바로 드러난다.
        Settings settings = new Settings((short) 28, (short) 2, null, null, ForecastBasis.DAILY_AVERAGE,
                SafetyStockBasis.DAILY_CONSUMPTION_PERCENT, new BigDecimal("0.40"), 1, 1);
        Value projected = Value.of(stock).add(Value.of(before).negate());
        Result plan = RecommendationOrderPlan.calculate(storeForecast(), settings, ARRIVAL, stock,
                new Consumption(Value.of(5), null, Value.of(before), projected, null));

        assertThat(plan.recommendedQuantity()).isEqualTo(expectedOrder);
        assertThat(plan.availableStock().display()).isEqualByComparingTo(BigDecimal.valueOf(expectedAvailable));
        if (shortage) {
            assertThat(plan.warnings()).containsExactly(RecommendationWarning.PRE_RECEIPT_SHORTAGE);
        } else {
            assertThat(plan.warnings()).isEmpty();
        }
    }

    @Test
    void roundsTheActualNeedUpToTwoLots() {
        Result plan = RecommendationOrderPlan.calculate(storeForecast(), dailySettings(null, 1), ARRIVAL, 7,
                new Consumption(Value.of(5), null, Value.of(5), Value.of(2), null));
        assertThat(plan.coverageConsumption().display()).isEqualByComparingTo("15");
        assertThat(plan.safetyStock().display()).isEqualByComparingTo("2");
        assertThat(plan.availableStock().display()).isEqualByComparingTo("2");
        assertThat(plan.recommendedQuantity()).isEqualTo(24);
        assertThat(plan.warnings()).isEmpty();
    }

    @Test
    void doesNotApplyMinimumWhenStockExactlyCoversDemandAndSafetyStock() {
        Result plan = RecommendationOrderPlan.calculate(storeForecast(), dailySettings(null, 25), ARRIVAL, 17,
                new Consumption(Value.of(5), null, Value.of(0), Value.of(17), null));
        assertThat(plan.recommendedQuantity()).isZero();
        assertThat(plan.warnings()).isEmpty();
    }

    @Test
    void usesLeadTimeConsumptionAndRoundsOnlyAfterApplyingTheMinimum() {
        Settings settings = new Settings((short) 56, (short) 3, (short) 2, null,
                ForecastBasis.DAILY_AVERAGE, SafetyStockBasis.LEAD_TIME_CONSUMPTION_PERCENT,
                new BigDecimal("0.75"), 25, 12);
        Result plan = RecommendationOrderPlan.calculate(storeForecast(), settings, ARRIVAL, 10,
                new Consumption(Value.of(5), Value.of(10), Value.of(10), Value.of(0), null));
        // 15 + 7.5 = 22.5 → 최소 주문량 25 → 발주 단위 12로 올림한 36.
        assertThat(plan.safetyStock().display()).isEqualByComparingTo("7.5");
        assertThat(plan.recommendedQuantity()).isEqualTo(36);
        assertThat(plan.warnings()).isEmpty();
    }

    @Test
    void emitsAllThreeWarningsWithoutReducingTheRoundedOrder() {
        AreaUsageReference reference = mock(AreaUsageReference.class);
        when(reference.getAverageDailyUsage()).thenReturn(BigDecimal.valueOf(5));
        when(reference.getSourceKey()).thenReturn("TEST_SOURCE");
        // 가용재고는 호출자가 넘긴 값이다. 입고 전 소비 기간의 정책을 여기서 결정하지 않는다.
        Result plan = RecommendationOrderPlan.calculate(RecommendationForecast.fromAreaReference(reference),
                dailySettings((short) 4, 1), ARRIVAL, 4,
                new Consumption(Value.of(5), null, Value.of(5), Value.of(0), Value.of(20)));
        // 올림 전 17은 유통기간 예상량 20보다 작지만 최종 발주량 24는 초과한다.
        assertThat(plan.recommendedQuantity()).isEqualTo(24);
        assertThat(plan.warnings()).containsExactlyInAnyOrder(RecommendationWarning.AREA_ESTIMATE,
                RecommendationWarning.PRE_RECEIPT_SHORTAGE, RecommendationWarning.EXPIRY_RISK);
    }

    @Test
    void equalityDoesNotTriggerShortageOrExpiryWarnings() {
        Result plan = RecommendationOrderPlan.calculate(storeForecast(), dailySettings((short) 5, 1), ARRIVAL, 5,
                new Consumption(Value.of(5), null, Value.of(5), Value.of(0), Value.of(24)));
        assertThat(plan.recommendedQuantity()).isEqualTo(24);
        assertThat(plan.warnings()).isEmpty();
    }

    private static Settings dailySettings(Short shelfLife, long minimum) {
        return new Settings((short) 28, (short) 3, null, shelfLife, ForecastBasis.DAILY_AVERAGE,
                SafetyStockBasis.DAILY_CONSUMPTION_PERCENT, new BigDecimal("0.40"), minimum, 12);
    }

    private static RecommendationForecast storeForecast() {
        RecommendationCalendar calendar = new RecommendationCalendar(Set.of(), List.of());
        return RecommendationForecast.fromDailyHistory(Map.of(ARRIVAL.minusDays(7), BigDecimal.valueOf(5)),
                day -> calendar.pattern(day).orElseThrow());
    }
}
