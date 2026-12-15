package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.inventory.enums.BusinessDayType;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** 날짜 유형과 시즌을 기준으로 매장 관측값의 일별 평균을 선택한다. */
final class RecommendationDailyDemand {

    private final Function<LocalDate, Pattern> classify;
    private final Map<Pattern, Average> byPattern;
    private final Average overall;

    /** 같은 분류 기준으로 관측일과 미래 대상일을 비교할 수 있게 표본을 묶는다. */
    RecommendationDailyDemand(Map<LocalDate, BigDecimal> observations,
                              Function<LocalDate, Pattern> classify) {
        if (observations.isEmpty()) {
            throw new IllegalArgumentException("일별 수요를 계산할 관측값이 필요합니다.");
        }

        Map<Pattern, Average> grouped = new HashMap<>();
        Average total = new Average(BigDecimal.ZERO, 0);
        for (Map.Entry<LocalDate, BigDecimal> observation : observations.entrySet()) {
            // 관측된 하루의 소비량과 관측 일수를 기록한다.
            Average sample = new Average(observation.getValue(), 1);

            // 해당 관측일의 날짜 유형·시즌·요일을 확인한다.
            Pattern pattern = classify.apply(observation.getKey());

            // 시즌이 확인된 날짜만 동일 패턴 비교용 표본에 포함한다.
            if (pattern != null) {
                grouped.merge(pattern, sample, Average::plus);
            }

            // 시즌이 없더라도 실제 관측한 소비량은 전체 평균에 포함한다.
            total = total.plus(sample);
        }

        this.classify = classify;
        this.byPattern = Map.copyOf(grouped);
        this.overall = total;
    }

    /** 일치 표본이 두 날 이상이면 그 평균을, 부족하면 전체 관측 평균을 반환한다. */
    Average estimate(LocalDate date) {

        // 사용자 지정 시즌에 포함되지 않는 날짜는 비교할 시즌이 없으므로
        // 해당 품목의 참조 기간 전체 관측 평균을 적용한다.
        Pattern pattern = classify.apply(date);

        if (pattern == null) {
            return overall;
        }

        // 날짜 유형·시즌·요일이 일치하는 관측 표본을 조회한다.
        Average matching = byPattern.get(pattern);

        // 일치 표본이 2일 이상이면 해당 평균을 사용한다.
        // 표본이 없거나 하루뿐이면 전체 관측 평균으로 보완한다.
        return matching != null && matching.days() >= 2
                ? matching
                : overall;
    }

    /**
     * 관측된 일별 소비량을 연도와 월별로 묶는다.
     * 마감으로 확인된 소비량 0은 관측 일수에 포함하고,
     * 관측 기록이 없는 날짜는 임의로 생성하지 않는다.
     */
    static Map<YearMonth, Average> groupByMonth(
            Map<LocalDate, BigDecimal> observations) {

        // 연도와 월을 함께 사용해 서로 다른 해의 같은 월이 합쳐지지 않도록 한다.
        Map<YearMonth, Average> monthly = new HashMap<>();

        for (Map.Entry<LocalDate, BigDecimal> observation
                : observations.entrySet()) {

            // 한국 업무일에서 연도와 월만 추출한다.
            YearMonth month = YearMonth.from(observation.getKey());

            // 관측된 하루의 소비량과 관측 일수 1일을 기록한다.
            // 소비량이 0인 마감일도 정상적인 관측 표본이다.
            Average sample = new Average(observation.getValue(), 1);

            // 같은 월의 소비량과 관측 일수를 누적한다.
            // 해당 월의 첫 번째 기록이면 새로운 항목을 생성한다.
            monthly.merge(month, sample, Average::plus);
        }

        // 집계 결과가 외부에서 변경되지 않도록 불변 Map으로 반환한다.
        return Map.copyOf(monthly);
    }

    /** 공휴일은 요일을 비교하지 않고, 나머지는 날짜 유형·시즌·요일을 모두 비교한다. */
    record Pattern(BusinessDayType dayType, String seasonKey, DayOfWeek weekday) {
        Pattern {
            Objects.requireNonNull(dayType);
            Objects.requireNonNull(seasonKey);
            weekday = dayType == BusinessDayType.PUBLIC_HOLIDAY ? null : Objects.requireNonNull(weekday);
        }
    }

    /** 나눗셈을 미뤄 전체 수요를 더할 때 중간 반올림이 생기지 않도록 한다. */
    record Average(BigDecimal total, int days) {
        private Average plus(Average other) {
            return new Average(total.add(other.total), days + other.days);
        }
    }
}