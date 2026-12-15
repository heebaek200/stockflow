package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.inventory.enums.BusinessDayType;
import com.stockflow.stockflow.recommendation.entity.StoreSeason;
import com.stockflow.stockflow.recommendation.enums.ForecastBasis;
import com.stockflow.stockflow.recommendation.enums.SafetyStockBasis;
import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService.Settings;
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

    /** 공휴일 기준 자료가 지원하는 날짜 범위다. */
    private static final LocalDate FIRST_DATE = LocalDate.of(2025, 1, 1);
    private static final LocalDate LAST_DATE = LocalDate.of(2027, 12, 31);

    /** 추천에 필요한 모든 날짜가 공휴일 자료 범위에 포함되는지 확인한다. */
    static boolean covers(RecommendationRun run, RecommendationInputs.Data data) {

        Settings settings = data.settings();

        // 다음 달 수요는 해당 월의 마지막 날까지 계산한다.
        if (run.today().isBefore(FIRST_DATE)
                || run.targetMonth().atEndOfMonth().isAfter(LAST_DATE)) {
            return false;
        }

        // 상권 참고량과 월평균 방식은 날짜별로 동일한 일평균을 사용한다.
        // 다음 달 날짜 유형별 수요에 필요한 공휴일 범위는 위에서 이미 검사했다.
        // 커버 기간, 납품 기간, 유통기한에는 추가 공휴일 정보가 필요하지 않다.
        if (!data.hasStoreHistory()
                || settings.forecastBasis() == ForecastBasis.MONTHLY_AVERAGE) {
            return true;
        }

        // 매장 이력의 날짜별 예측은 공휴일·시즌·요일을 비교한다.
        // 실제 관측일이 공휴일 자료 시작일보다 앞서면 산출할 수 없다.
        if (data.consumption().firstKey().isBefore(FIRST_DATE)) {
            return false;
        }

        // 커버 기간과 유통기한 중 더 긴 기간까지 확인한다.
        int days = Math.max(settings.coverageDays(),
                settings.shelfLifeDays() == null ? 0 : settings.shelfLifeDays());

        if (run.expectedReceiptOn().plusDays(days - 1L).isAfter(LAST_DATE)) {
            return false;
        }

        // 납품 소요량 기준일 때만 납품 기간을 추가로 검사한다.
        return settings.safetyStockBasis()
                != SafetyStockBasis.LEAD_TIME_CONSUMPTION_PERCENT
                || !run.today().plusDays(settings.leadTimeDays() - 1L)
                .isAfter(LAST_DATE);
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