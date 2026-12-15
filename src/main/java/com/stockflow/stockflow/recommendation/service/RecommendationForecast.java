package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.inventory.enums.BusinessDayType;
import com.stockflow.stockflow.recommendation.entity.AreaUsageReference;
import com.stockflow.stockflow.recommendation.enums.RecommendationSource;
import com.stockflow.stockflow.recommendation.service.RecommendationDailyDemand.Average;
import com.stockflow.stockflow.recommendation.service.RecommendationDailyDemand.Pattern;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;
import java.util.function.Function;

/**
 * 매장 소비 이력 또는 상권 참고량을 일별 예상 소모량으로 변환한다.
 * 동일한 산정 근거를 다음 달 수요와 발주 커버 기간 계산에 사용한다.
 */
final class RecommendationForecast {

    // 추천 산정에 사용한 데이터 출처를 보존한다.
    private final RecommendationSource source;

    // 상권 자료를 사용한 경우 해당 자료의 출처 키를 보존한다.
    private final String sourceKey;

    // 날짜를 전달하면 해당 날짜의 예상 소모량을 반환하는 계산 함수다.
    private final Function<LocalDate, Value> estimate;

    private RecommendationForecast(
            RecommendationSource source,
            String sourceKey,
            Function<LocalDate, Value> estimate) {

        this.source = source;
        this.sourceKey = sourceKey;
        this.estimate = estimate;
    }

    /**
     * 매장 관측 이력으로 날짜별 예상 소모량을 계산한다.
     * 날짜 유형·시즌·요일에 맞는 표본이 부족하면 전체 관측 평균을 사용한다.
     */
    static RecommendationForecast fromDailyHistory(
            Map<LocalDate, BigDecimal> observations,
            Function<LocalDate, Pattern> classify) {

        // 관측값을 날짜 유형·시즌·요일별로 미리 묶어 반복 조회를 줄인다.
        RecommendationDailyDemand demand =
                new RecommendationDailyDemand(observations, classify);

        return new RecommendationForecast(
                RecommendationSource.STORE_HISTORY,
                null,
                date -> {
                    // 대상 날짜와 일치하는 표본 또는 전체 관측 평균을 가져온다.
                    Average average = demand.estimate(date);

                    // 중간 반올림을 방지하기 위해 총소모량과 관측 일수를 분리해 보존한다.
                    return new Value(
                            average.total(),
                            BigDecimal.valueOf(average.days()));
                });
    }

    /**
     * 월평균 템플릿에 사용할 월별 관측 결과를 일 기준 소모량으로 변환한다.
     * 월마다 서로 다른 일수와 윤년을 기존 계산 모듈에서 반영한다.
     */
    static RecommendationForecast fromMonthlyHistory(
            Map<YearMonth, Average> selectedMonths) {

        // 월별 예상 소모량과 전체 월 일수를 이용해 일평균을 구한다.
        Value dailyAverage =
                RecommendationDemandPeriods.monthlyDailyAverage(selectedMonths);

        // 월평균 템플릿에서 산출한 일 기준값을 사용한다.
        return new RecommendationForecast(
                RecommendationSource.STORE_HISTORY,
                null,
                date -> dailyAverage);
    }

    /**
     * 매장 자체 이력이 부족할 때 선정된 상권 참고량을 사용한다.
     * 상권 비교 조건과 기준 단위 확인을 마친 자료만 전달받는다.
     */
    static RecommendationForecast fromAreaReference(
            AreaUsageReference reference) {

        // 상권 자료에 저장된 일평균 소모량을 그대로 사용한다.
        // 별도의 소실률 보정이나 레시피 계산은 적용하지 않는다.
        Value dailyAverage = new Value(
                reference.getAverageDailyUsage(),
                BigDecimal.ONE);

        // 이후 스냅샷에 산정 근거를 남길 수 있도록 출처 키도 보존한다.
        return new RecommendationForecast(
                RecommendationSource.AREA_REFERENCE,
                reference.getSourceKey(),
                date -> dailyAverage);
    }

    /** 지정한 날짜 하루의 예상 소모량을 반환한다. */
    Value dailyDemand(LocalDate date) {
        return estimate.apply(date);
    }

    /**
     * 추천 실행일을 기준으로 다음 달 전체 예상 소모량을 계산한다.
     * 평일·주말·공휴일을 구분하여 각각 합산한다.
     */
    Map<BusinessDayType, Value> nextMonthDemand(
            LocalDate today, RecommendationCalendar calendar) {

        // 12월에 실행하면 다음 해 1월로 자동 전환된다.
        YearMonth targetMonth = YearMonth.from(today).plusMonths(1);

        // 다음 달 1일부터 말일까지 날짜별 예상 소모량을 합산한다.
        return RecommendationDemandPeriods.byDayType(
                targetMonth, calendar, estimate);
    }

    /**
     * 예정 입고일부터 커버 기간 마지막 날까지 예상 소모량을 합산한다.
     * 월말이나 연말을 넘어가더라도 설정된 일수를 유지한다.
     */
    Value coverageDemand(LocalDate expectedReceiptOn, int coverageDays) {
        return RecommendationDemandPeriods.sum(
                expectedReceiptOn, coverageDays, estimate);
    }

    /**
     * 입고 전 소비량과 유통기한 내 소비량 등 별도 기간의 수요를 계산한다.
     * 시작일은 포함하며, 기간이 0일이면 예상 소모량도 0이다.
     */
    Value periodDemand(LocalDate start, int days) {
        return RecommendationDemandPeriods.sum(start, days, estimate);
    }

    /** 추천에 사용한 매장 이력 또는 상권 자료 출처를 반환한다. */
    RecommendationSource source() {
        return source;
    }

    /** 상권 자료의 원본 출처 키를 반환한다. */
    String sourceKey() {
        return sourceKey;
    }
}