package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow.inventory.enums.BusinessDayType;
import com.stockflow.stockflow.recommendation.entity.StoreSeason;
import com.stockflow.stockflow.recommendation.service.RecommendationDailyDemand.Pattern;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** 공휴일 우선순위와 기본·사용자 시즌의 날짜 경계를 검증한다. */
class RecommendationCalendarTest {

    @Test
    void classifiesHolidayBeforeWeekendAndKeepsDefaultSeasonBoundaries() {
        LocalDate saturday = LocalDate.of(2026, 2, 28);
        RecommendationCalendar calendar = new RecommendationCalendar(Set.of(saturday), List.of());

        assertThat(calendar.pattern(saturday))
                .contains(new Pattern(BusinessDayType.PUBLIC_HOLIDAY, "WINTER", null));
        assertThat(calendar.pattern(saturday.plusDays(1)))
                .contains(new Pattern(BusinessDayType.WEEKEND, "SPRING", DayOfWeek.SUNDAY));
        assertThat(calendar.pattern(saturday.plusDays(2)))
                .contains(new Pattern(BusinessDayType.WEEKDAY, "SPRING", DayOfWeek.MONDAY));
        assertThat(calendar.pattern(LocalDate.of(2026, 6, 1)).map(Pattern::seasonKey)).contains("SUMMER");
        assertThat(calendar.pattern(LocalDate.of(2026, 9, 1)).map(Pattern::seasonKey)).contains("AUTUMN");
    }

    @Test
    void includesBothEndsOfCustomSeasonAcrossNewYearAndExposesGaps() {
        StoreSeason winter = season(7L, 12, 15, 2, 15);
        StoreSeason spring = season(8L, 3, 10, 5, 31);
        RecommendationCalendar calendar = new RecommendationCalendar(Set.of(), List.of(winter, spring));

        assertThat(calendar.pattern(LocalDate.of(2026, 12, 14))).isEmpty();
        assertThat(calendar.pattern(LocalDate.of(2026, 12, 15)).map(Pattern::seasonKey)).contains("STORE:7");
        assertThat(calendar.pattern(LocalDate.of(2027, 1, 1)).map(Pattern::seasonKey)).contains("STORE:7");
        assertThat(calendar.pattern(LocalDate.of(2027, 2, 15)).map(Pattern::seasonKey)).contains("STORE:7");
        assertThat(calendar.pattern(LocalDate.of(2027, 2, 16))).isEmpty();
        assertThat(calendar.pattern(LocalDate.of(2027, 3, 10)).map(Pattern::seasonKey)).contains("STORE:8");
        assertThat(calendar.pattern(LocalDate.of(2027, 5, 31)).map(Pattern::seasonKey)).contains("STORE:8");
        assertThat(calendar.pattern(LocalDate.of(2027, 6, 1))).isEmpty();
    }

    @Test
    void includesUnclassifiedDaysOnlyInOverallAverageAndForecastsAcrossSeasonEnd() {
        RecommendationCalendar calendar = new RecommendationCalendar(Set.of(),
                List.of(season(10L, 3, 1, 3, 16)));
        RecommendationForecast forecast = RecommendationForecast.fromDailyHistory(Map.of(
                LocalDate.of(2026, 2, 17), BigDecimal.ZERO,
                LocalDate.of(2026, 2, 24), BigDecimal.valueOf(28),
                LocalDate.of(2026, 3, 2), BigDecimal.valueOf(4),
                LocalDate.of(2026, 3, 9), BigDecimal.valueOf(8)),
                day -> calendar.pattern(day).orElse(null));

        // 시즌 마지막 월요일은 6, 다음 날은 미지정 화요일끼리의 평균 14가 아닌 전체 평균 10이다.
        LocalDate lastDay = LocalDate.of(2026, 3, 16);
        assertThat(forecast.dailyDemand(lastDay).display()).isEqualByComparingTo("6");
        assertThat(forecast.dailyDemand(lastDay.plusDays(1)).display()).isEqualByComparingTo("10");
        assertThat(forecast.coverageDemand(lastDay, 2).display()).isEqualByComparingTo("16");
    }

    @Test
    void usesOverallWhenAllSamplesFallOutsideConfiguredSeasons() {
        RecommendationCalendar calendar = new RecommendationCalendar(Set.of(),
                List.of(season(11L, 6, 1, 8, 31)));
        RecommendationForecast forecast = RecommendationForecast.fromDailyHistory(Map.of(
                LocalDate.of(2026, 5, 18), BigDecimal.ZERO,
                LocalDate.of(2026, 5, 25), BigDecimal.TEN),
                day -> calendar.pattern(day).orElse(null));

        // 시즌 진입 전후 모두 비교 가능한 패턴이 없어도 관측값 평균으로 산출한다.
        assertThat(forecast.dailyDemand(LocalDate.of(2026, 5, 31)).display()).isEqualByComparingTo("5");
        assertThat(forecast.dailyDemand(LocalDate.of(2026, 6, 1)).display()).isEqualByComparingTo("5");
    }

    @Test
    void usesFebruary29OnlyWhenItOccursInTheCalendar() {
        RecommendationCalendar calendar = new RecommendationCalendar(Set.of(),
                List.of(season(9L, 2, 29, 2, 29)));

        assertThat(calendar.pattern(LocalDate.of(2027, 2, 28))).isEmpty();
        assertThat(calendar.pattern(LocalDate.of(2028, 2, 29)).map(Pattern::seasonKey)).contains("STORE:9");
        assertThat(calendar.pattern(LocalDate.of(2028, 3, 1))).isEmpty();
    }

    private static StoreSeason season(long id, int startMonth, int startDay, int endMonth, int endDay) {
        StoreSeason season = mock(StoreSeason.class);
        when(season.getId()).thenReturn(id);
        when(season.getStartMonth()).thenReturn((short) startMonth);
        when(season.getStartDay()).thenReturn((short) startDay);
        when(season.getEndMonth()).thenReturn((short) endMonth);
        when(season.getEndDay()).thenReturn((short) endDay);
        return season;
    }
}
