package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService.Settings;
import com.stockflow.stockflow.recommendation.service.RecommendationExecutionService.CalculationBasis;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import java.time.LocalDate;
import java.util.function.Function;

/**
 * 입고 전 소비 기간과 안전재고 계산의 기준을 결정한다.
 * 날짜별 예상 소모량은 기존 추천 예측 모듈을 재사용한다.
 */
final class RecommendationCalculationBasis {

    private RecommendationCalculationBasis() {}

    /**
     * 추천 실행일과 예정 입고일을 기준으로
     * 예상 소비 기간 및 안전재고용 일평균을 계산한다.
     */
    static CalculationBasis create(
            LocalDate today,
            LocalDate expectedReceiptOn,
            Settings settings,
            Function<LocalDate, Value> dailyDemand) {

        // 한국 업무일 기준 오늘부터 입고 전날까지 소비량을 계산한다.
        // 당일 입고라면 두 날짜의 차이가 0일이 된다.
        LocalDate beforeReceiptStart = today;

        // 납품 소요 기간의 예상 소비량은 오늘부터 계산한다.
        // 실제 합산 일수는 품목 설정의 leadTimeDays를 사용한다.
        LocalDate leadTimeStart = today;

        // 예정 입고일부터 설정된 커버 기간의 예상 소비량을 합산한다.
        // 날짜별 시즌, 요일, 공휴일이 반영된 예측값을 사용한다.
        Value coverageConsumption =
                RecommendationDemandPeriods.sum(
                        expectedReceiptOn,
                        settings.coverageDays(),
                        dailyDemand);

        // 커버 기간 전체 예상 소비량을 커버 일수로 나눈다.
        // 안전재고 계산 전에 반올림하거나 올림하지 않는다.
        Value dailyAverage = coverageConsumption.divide(
                Value.of(settings.coverageDays()));

        // 기존 발주량 계산 서비스가 사용할 계산 기준을 반환한다.
        return new CalculationBasis(
                beforeReceiptStart,
                leadTimeStart,
                dailyAverage);
    }
}