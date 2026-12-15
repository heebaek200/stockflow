package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.inventory.enums.BusinessDayType;
import com.stockflow.stockflow.recommendation.entity.StoreSeason;
import com.stockflow.stockflow.recommendation.service.RecommendationDailyDemand.Pattern;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** 준비된 공휴일과 점포 시즌을 기준으로 한국 업무일을 분류한다. */
final class RecommendationCalendar {

    private final Set<LocalDate> publicHolidays;
    private final List<SeasonPeriod> customSeasons;

    RecommendationCalendar(Set<LocalDate> publicHolidays, List<StoreSeason> seasons) {
        this.publicHolidays = Set.copyOf(publicHolidays);
        this.customSeasons = seasons.stream()
                .map(season -> new SeasonPeriod(
                        "STORE:" + season.getId(),
                        MonthDay.of(season.getStartMonth(), season.getStartDay()),
                        MonthDay.of(season.getEndMonth(), season.getEndDay())))
                .toList();
    }

    /** 주말과 겹치는 공휴일도 공휴일 유형에 한 번만 포함한다. */
    BusinessDayType dayType(LocalDate date) {
        if (publicHolidays.contains(date)) {
            return BusinessDayType.PUBLIC_HOLIDAY;
        }
        DayOfWeek weekday = date.getDayOfWeek();
        return weekday == DayOfWeek.SATURDAY || weekday == DayOfWeek.SUNDAY
                ? BusinessDayType.WEEKEND : BusinessDayType.WEEKDAY;
    }

    /** 예측에 사용할 날짜 유형·시즌·요일을 만든다. 사용자 시즌의 빈 구간은 호출부에서 처리한다. */
    Optional<Pattern> pattern(LocalDate date) {
        if (customSeasons.isEmpty()) {
            return Optional.of(new Pattern(dayType(date), defaultSeasonKey(date), date.getDayOfWeek()));
        }

        MonthDay monthDay = MonthDay.from(date);
        return customSeasons.stream()
                .filter(season -> season.contains(monthDay))
                .findFirst()
                .map(season -> new Pattern(dayType(date), season.key(), date.getDayOfWeek()));
    }

    /** 점포에 저장된 시즌이 없을 때 사용하는 기본 시즌이다. */
    private static String defaultSeasonKey(LocalDate date) {
        return switch (date.getMonthValue()) {
            case 3, 4, 5 -> "SPRING";
            case 6, 7, 8 -> "SUMMER";
            case 9, 10, 11 -> "AUTUMN";
            default -> "WINTER";
        };
    }

    /** 시작일에서 종료일까지 포함한다. 연말을 넘으면 두 구간 중 하나에 속하는지 본다. */
    private record SeasonPeriod(String key, MonthDay start, MonthDay end) {
        private boolean contains(MonthDay date) {
            boolean onOrAfterStart = date.compareTo(start) >= 0;
            boolean onOrBeforeEnd = date.compareTo(end) <= 0;
            return start.compareTo(end) <= 0
                    ? onOrAfterStart && onOrBeforeEnd
                    : onOrAfterStart || onOrBeforeEnd;
        }
    }
}