package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.recommendation.enums.ForecastBasis;
import com.stockflow.stockflow.recommendation.enums.SafetyStockBasis;
import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService.Settings;
import com.stockflow.stockflow.recommendation.service.RecommendationExecutionService.CalculationBasis;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** 커버 기간을 한 번만 순회하고 합계와 안전재고를 중간 반올림 없이 계산하는지 확인한다. */
class RecommendationCalculationBasisTest {
    private static final Settings SETTINGS = new Settings((short) 28, (short) 3, (short) 2, null,
            ForecastBasis.DAILY_AVERAGE, SafetyStockBasis.DAILY_CONSUMPTION_PERCENT,
            new BigDecimal("0.40"), 1, 1);

    @Test
    void bothPeriodsStartTodayButAverageUsesOnlyCoverageDaysAcrossYearEnd() {
        LocalDate today = LocalDate.of(2026, 12, 28);
        LocalDate arrival = today.plusDays(3);
        List<LocalDate> visited = new ArrayList<>();
        // 입고일과 같은 금요일은 8, 일치 표본이 없는 나머지 이틀은 전체 평균 7이다.
        RecommendationCalendar calendar = new RecommendationCalendar(Set.of(), List.of());
        RecommendationForecast forecast = RecommendationForecast.fromDailyHistory(Map.of(
                arrival.minusDays(7), BigDecimal.valueOf(8),
                arrival.minusDays(14), BigDecimal.valueOf(8),
                arrival.minusDays(8), BigDecimal.valueOf(5)), date -> {
                    visited.add(date);
                    return calendar.pattern(date).orElseThrow();
                });
        // 관측 표본을 준비한 뒤 커버 기간 동안의 날짜 분류 횟수만 측정한다.
        visited.clear();
        CalculationBasis basis = RecommendationCalculationBasis.create(today, arrival, SETTINGS, forecast::dailyDemand);
        assertThat(basis.beforeReceiptStart()).isEqualTo(today);
        assertThat(basis.leadTimeStart()).isEqualTo(today);
        RecommendationOrderPlan.Consumption input = new RecommendationOrderPlan.Consumption(
                basis.coverageConsumption(), null, Value.of(0), Value.of(0), null);
        RecommendationOrderPlan.Result plan = RecommendationOrderPlan.calculate(forecast, SETTINGS, 0, input);
        assertThat(visited).containsExactly(arrival, arrival.plusDays(1), arrival.plusDays(2));
        assertThat(plan.coverageConsumption().display()).isEqualByComparingTo("22");
        // 안전재고 22/3 × 0.4 = 44/15가 반올림 없이 유지된다.
        Value safety = plan.safetyStock();
        assertThat(safety.numerator().multiply(BigDecimal.valueOf(15)))
                .isEqualByComparingTo(safety.denominator().multiply(BigDecimal.valueOf(44)));
    }

    @Test
    void sameDayArrivalHasNoPreReceiptDaysAndIncludesLeapDay() {
        LocalDate today = LocalDate.of(2028, 2, 29);
        CalculationBasis basis = RecommendationCalculationBasis.create(today, today, SETTINGS,
                date -> Value.of(date.equals(today) ? 9 : 0));
        assertThat(basis.beforeReceiptStart()).isEqualTo(today);
        assertThat(basis.coverageConsumption().display()).isEqualByComparingTo("9");
    }
}
