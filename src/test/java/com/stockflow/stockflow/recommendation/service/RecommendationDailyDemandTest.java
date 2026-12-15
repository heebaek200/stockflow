package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockflow.stockflow.inventory.enums.BusinessDayType;
import com.stockflow.stockflow.recommendation.service.RecommendationDailyDemand.Average;
import com.stockflow.stockflow.recommendation.service.RecommendationDailyDemand.Pattern;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** 날짜별 일치 표본 경계와 평균을 유지하는 방식을 검증한다. */
class RecommendationDailyDemandTest {

    private static final LocalDate FIRST_MONDAY = LocalDate.of(2026, 3, 2);
    private static final LocalDate SECOND_MONDAY = FIRST_MONDAY.plusWeeks(1);
    private static final LocalDate TARGET_MONDAY = SECOND_MONDAY.plusWeeks(1);
    private static final LocalDate TUESDAY = FIRST_MONDAY.plusDays(1);

    @Test
    void countsClosedZeroButDoesNotInventMissingDays() {
        Map<YearMonth, Average> monthly = RecommendationDailyDemand.groupByMonth(Map.of(
                LocalDate.of(2026, 11, 28), BigDecimal.TEN,
                LocalDate.of(2026, 11, 29), BigDecimal.valueOf(20),
                LocalDate.of(2026, 11, 30), BigDecimal.ZERO,
                LocalDate.of(2026, 12, 1), BigDecimal.valueOf(15),
                LocalDate.of(2026, 12, 3), BigDecimal.valueOf(25)));

        // 11월 30일은 확인된 0이고, 12월 2일은 관측 기록 자체가 없다.
        assertThat(monthly).hasSize(2)
                .containsEntry(YearMonth.of(2026, 11), new Average(BigDecimal.valueOf(30), 3))
                .containsEntry(YearMonth.of(2026, 12), new Average(BigDecimal.valueOf(40), 2));
    }

    @Test
    void keepsJanuaryOfDifferentYearsSeparateAndDoesNotFillEmptyMonths() {
        Map<YearMonth, Average> monthly = RecommendationDailyDemand.groupByMonth(Map.of(
                LocalDate.of(2025, 1, 31), BigDecimal.ZERO,
                LocalDate.of(2026, 1, 1), BigDecimal.TEN));
        assertThat(monthly).hasSize(2)
                .containsEntry(YearMonth.of(2025, 1), new Average(BigDecimal.ZERO, 1))
                .containsEntry(YearMonth.of(2026, 1), new Average(BigDecimal.TEN, 1));
        assertThat(RecommendationDailyDemand.groupByMonth(Map.of())).isEmpty();
    }

    @Test
    void usesOverallAverageWithOneMatchAndMatchingAverageWithTwoMatches() {
        Function<LocalDate, Pattern> classify = classifier(Set.of());
        RecommendationDailyDemand oneMatch = new RecommendationDailyDemand(
                Map.of(FIRST_MONDAY, BigDecimal.valueOf(4), TUESDAY, BigDecimal.valueOf(10)), classify);
        RecommendationDailyDemand twoMatches = new RecommendationDailyDemand(
                Map.of(FIRST_MONDAY, BigDecimal.valueOf(4), SECOND_MONDAY, BigDecimal.valueOf(8),
                        TUESDAY, BigDecimal.valueOf(10)), classify);

        assertThat(oneMatch.estimate(TARGET_MONDAY)).isEqualTo(new Average(BigDecimal.valueOf(14), 2));
        assertThat(twoMatches.estimate(TARGET_MONDAY)).isEqualTo(new Average(BigDecimal.valueOf(12), 2));
    }

    @Test
    void matchesHolidaysAcrossDifferentWeekdaysWithinTheSameSeason() {
        LocalDate saturdayHoliday = FIRST_MONDAY.plusDays(5);
        LocalDate wednesdayHoliday = FIRST_MONDAY.plusDays(9);
        LocalDate fridayHoliday = FIRST_MONDAY.plusDays(11);
        RecommendationDailyDemand demand = new RecommendationDailyDemand(
                Map.of(saturdayHoliday, BigDecimal.valueOf(6), wednesdayHoliday, BigDecimal.valueOf(10),
                        TUESDAY, BigDecimal.valueOf(99)),
                classifier(Set.of(saturdayHoliday, wednesdayHoliday, fridayHoliday)));

        assertThat(demand.estimate(fridayHoliday)).isEqualTo(new Average(BigDecimal.valueOf(16), 2));
    }

    @Test
    void preservesConfirmedZeroAndFallsBackWhenTheSeasonDiffers() {
        RecommendationDailyDemand demand = new RecommendationDailyDemand(
                Map.of(FIRST_MONDAY, BigDecimal.ZERO, SECOND_MONDAY, BigDecimal.valueOf(8),
                        TUESDAY, BigDecimal.valueOf(11)), classifier(Set.of()));

        assertThat(demand.estimate(TARGET_MONDAY)).isEqualTo(new Average(BigDecimal.valueOf(8), 2));
        assertThat(demand.estimate(LocalDate.of(2026, 6, 1))).isEqualTo(new Average(BigDecimal.valueOf(19), 3));
    }

    @Test
    void rejectsAnEmptySampleInsteadOfReturningZeroDemand() {
        assertThatThrownBy(() -> new RecommendationDailyDemand(Map.of(), classifier(Set.of())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Function<LocalDate, Pattern> classifier(Set<LocalDate> holidays) {
        return date -> {
            BusinessDayType type = holidays.contains(date) ? BusinessDayType.PUBLIC_HOLIDAY
                    : date.getDayOfWeek().getValue() >= 6 ? BusinessDayType.WEEKEND : BusinessDayType.WEEKDAY;
            String seasonKey = date.getMonthValue() == 3 ? "SPRING" : "SUMMER";
            return new Pattern(type, seasonKey, date.getDayOfWeek());
        };
    }
}
