package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockflow.stockflow.inventory.enums.BusinessDayType;
import com.stockflow.stockflow.recommendation.service.RecommendationDailyDemand.Average;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** 다음 달 수요 계획과 입고일부터의 커버 기간을 독립적으로 검증한다. */
class RecommendationDemandPeriodsTest {

    @Test
    void includesLeapDayAndCountsAHolidayWeekendOnlyAsHoliday() {
        RecommendationCalendar calendar = new RecommendationCalendar(
                Set.of(LocalDate.of(2028, 2, 5)), List.of());
        Map<BusinessDayType, Value> demand = RecommendationDemandPeriods.byDayType(
                YearMonth.of(2028, 2), calendar, date -> Value.of(5));

        assertThat(demand).containsEntry(BusinessDayType.WEEKDAY, Value.of(105))
                .containsEntry(BusinessDayType.WEEKEND, Value.of(35))
                .containsEntry(BusinessDayType.PUBLIC_HOLIDAY, Value.of(5));
        assertThat(demand.values().stream().reduce(Value.of(0), Value::add)).isEqualTo(Value.of(145));
    }

    @Test
    void startsAtExpectedReceiptAndCrossesMonthBoundaryWithoutChangingThePlan() {
        LocalDate arrival = LocalDate.of(2028, 1, 30);
        Value coverage = RecommendationDemandPeriods.sum(arrival, 3,
                date -> Value.of(date.getMonth() == Month.JANUARY ? 2 : 5));

        assertThat(coverage).isEqualTo(Value.of(9));
        assertThat(RecommendationDemandPeriods.sum(arrival, 0, date -> Value.of(5))).isEqualTo(Value.of(0));
    }

    @Test
    void addsRepeatingAveragesBeforeRounding() {
        LocalDate start = LocalDate.of(2028, 2, 28);
        Value third = new Value(BigDecimal.ONE, BigDecimal.valueOf(3));
        Value twoThirdsAndSeventh = RecommendationDemandPeriods.sum(start, 3,
                date -> date.equals(start.plusDays(2))
                        ? new Value(BigDecimal.ONE, BigDecimal.valueOf(7)) : third);

        assertThat(twoThirdsAndSeventh.numerator()).isEqualByComparingTo("17");
        assertThat(twoThirdsAndSeventh.denominator()).isEqualByComparingTo("21");
        Value total = RecommendationDemandPeriods.sum(start, 3, date -> third);
        assertThat(total.numerator()).isEqualByComparingTo(total.denominator());
    }

    @Test
    void weightsMonthlyAveragesByCalendarDaysAndPreservesFractionalCoverage() {
        Value daily = RecommendationDemandPeriods.monthlyDailyAverage(Map.of(
                YearMonth.of(2024, 2), new Average(BigDecimal.valueOf(30), 2),
                YearMonth.of(2024, 3), new Average(BigDecimal.valueOf(18), 3)));
        Value coverage = RecommendationDemandPeriods.sum(LocalDate.of(2024, 4, 2), 4, date -> daily);

        assertThat(daily.numerator()).isEqualByComparingTo(daily.denominator().multiply(new BigDecimal("10.35")));
        assertThat(coverage.numerator()).isEqualByComparingTo(
                coverage.denominator().multiply(new BigDecimal("41.4")));
    }

    @Test
    void distinguishesAClosedZeroFromAMonthWithoutObservations() {
        YearMonth month = YearMonth.of(2024, 2);
        Value zero = RecommendationDemandPeriods.monthlyDailyAverage(
                Map.of(month, new Average(BigDecimal.ZERO, 1)));

        assertThat(zero.isZero()).isTrue();
        assertThatThrownBy(() -> RecommendationDemandPeriods.monthlyDailyAverage(
                Map.of(month, new Average(BigDecimal.ZERO, 0))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RecommendationDemandPeriods.monthlyDailyAverage(Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
