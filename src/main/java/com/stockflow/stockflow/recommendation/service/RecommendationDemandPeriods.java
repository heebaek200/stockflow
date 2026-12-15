package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.inventory.enums.BusinessDayType;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Function;

/** 같은 일별 예상량을 월간 수요와 발주 커버 기간에 각각 합산한다. */
final class RecommendationDemandPeriods {

    private RecommendationDemandPeriods() {}

    /** 대상 월 전체를 날짜 유형별로 합산한다. 날짜가 없는 유형의 합계는 0이다. */
    static Map<BusinessDayType, Value> byDayType(
            YearMonth targetMonth, RecommendationCalendar calendar, Function<LocalDate, Value> estimate) {
        Map<BusinessDayType, Value> totals = new EnumMap<>(BusinessDayType.class);
        for (BusinessDayType type : BusinessDayType.values()) {
            totals.put(type, Value.of(0));
        }

        LocalDate first = targetMonth.atDay(1);
        for (int offset = 0; offset < targetMonth.lengthOfMonth(); offset++) {
            LocalDate date = first.plusDays(offset);
            totals.merge(calendar.dayType(date), estimate.apply(date), RecommendationDemandPeriods::addExact);
        }
        return Collections.unmodifiableMap(totals);
    }

    /** 시작일을 포함해 지정한 일수만큼 예상 소모량을 더한다. */
    static Value sum(LocalDate start, int days, Function<LocalDate, Value> estimate) {
        Value total = Value.of(0);
        for (int offset = 0; offset < days; offset++) {
            total = addExact(total, estimate.apply(start.plusDays(offset)));
        }
        return total;
    }

    /** 선택한 월의 관측량을 각 월의 전체 일수로 환산해 일 기준 소모량을 구한다. */
    static Value monthlyDailyAverage(Map<YearMonth, RecommendationDailyDemand.Average> selectedMonths) {
        if (selectedMonths.isEmpty()) {
            throw new IllegalArgumentException("월평균 산정에 사용할 월이 필요합니다.");
        }

        Value monthlyUsageTotal = Value.of(0);
        long calendarDays = 0;
        for (Map.Entry<YearMonth, RecommendationDailyDemand.Average> entry : selectedMonths.entrySet()) {
            YearMonth month = entry.getKey();
            RecommendationDailyDemand.Average observed = entry.getValue();
            if (observed.days() <= 0) {
                throw new IllegalArgumentException("선택한 월에 관측 일자가 필요합니다.");
            }

            // 월 일평균을 그 달 전체 일수로 환산한다. 윤년 2월은 29일을 적용한다.
            int daysInMonth = month.lengthOfMonth();
            Value dailyAverage = new Value(observed.total(), BigDecimal.valueOf(observed.days()));
            monthlyUsageTotal = addExact(monthlyUsageTotal, dailyAverage.multiply(Value.of(daysInMonth)));
            calendarDays += daysInMonth;
        }

        // 월량 평균과 월 일수 평균에서 같은 월 수가 약분된다.
        return monthlyUsageTotal.divide(Value.of(calendarDays));
    }

    /** 분모를 최소공배수로 맞춰 나눗셈 반올림 없이 합산한다. */
    private static Value addExact(Value left, Value right) {
        BigDecimal divisor = new BigDecimal(left.denominator().toBigIntegerExact()
                .gcd(right.denominator().toBigIntegerExact()));
        BigDecimal leftFactor = right.denominator().divide(divisor);
        BigDecimal rightFactor = left.denominator().divide(divisor);
        BigDecimal numerator = left.numerator().multiply(leftFactor)
                .add(right.numerator().multiply(rightFactor));
        return new Value(numerator, left.denominator().multiply(leftFactor));
    }
}
