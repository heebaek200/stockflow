package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.recommendation.enums.RecommendationSource;
import com.stockflow.stockflow.recommendation.enums.RecommendationWarning;
import com.stockflow.stockflow.recommendation.enums.SafetyStockBasis;
import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService.Settings;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * 예상 소모량과 품목별 발주 설정을 이용해 권장 추가 발주량을 계산한다.
 * 발주량 계산 결과와 품절·유통기한 위험을 함께 반환한다.
 */
final class RecommendationOrderPlan {

    private RecommendationOrderPlan() {}

    /**
     * 입고일 기준 예상 가용재고와 기간별 예상 소모량을 바탕으로
     * 안전재고, 권장 발주량 및 추천 경고를 계산한다.
     */
    static Result calculate(
            RecommendationForecast forecast,
            Settings settings,
            long currentStock,
            Consumption consumption) {

        // 최초 계산한 커버 기간 예상 소비량을 재사용한다.
        Value coverageConsumption = consumption.coverageConsumption();

        // 커버 기간의 합계로 일평균을 계산한다.
        // 날짜별 소모량을 다시 조회하거나 합산하지 않는다.
        Value dailyAverage = coverageConsumption.divide(
                Value.of(settings.coverageDays()));

        // 품목별 기준에 따라 안전재고를 계산한다.
        Value safetyStock = RecommendationOrderFormula.safetyStock(
                settings.safetyStockBasis(),
                settings.safetyStockRate(),
                dailyAverage,
                consumption.leadTimeConsumption());

        // 추가 필요량에 최소 주문 수량을 적용하고 최종 발주 단위로 올린다.
        // 이미 발주했지만 입고되지 않은 수량은 공제하지 않는다.
        long recommendedQuantity = RecommendationOrderFormula.recommendedQuantity(
                coverageConsumption,
                safetyStock,
                consumption.availableStock(),
                settings.minimumOrderQuantity(),
                settings.orderMultiple());

        // 권장량에 영향을 주지 않고 해당하는 경고만 별도로 수집한다.
        List<RecommendationWarning> warnings = collectWarnings(
                forecast.source(),
                currentStock,
                recommendedQuantity,
                consumption);

        // 응답 생성과 스냅샷 저장에 동일한 계산 결과를 사용한다.
        return new Result(
                coverageConsumption,
                consumption.availableStock(),
                safetyStock,
                recommendedQuantity,
                warnings);
    }

    /** 추천 근거와 재고 상태를 확인해 해당하는 경고를 모두 수집한다. */
    private static List<RecommendationWarning> collectWarnings(
            RecommendationSource source,
            long currentStock,
            long recommendedQuantity,
            Consumption consumption) {

        List<RecommendationWarning> warnings = new ArrayList<>();

        // 매장 자체 이력이 부족해 상권 참고량을 사용했다는 사실을 표시한다.
        if (source == RecommendationSource.AREA_REFERENCE) {
            warnings.add(RecommendationWarning.AREA_ESTIMATE);
        }

        // 입고 전에 예상되는 소비량이 현재고를 초과하면 품절 위험을 표시한다.
        if (RecommendationOrderFormula.hasPreReceiptShortage(
                currentStock, consumption.beforeReceiptConsumption())) {
            warnings.add(RecommendationWarning.PRE_RECEIPT_SHORTAGE);
        }

        // 발주 단위 올림까지 완료한 권장량이 유통기한 내 예상 소비량을
        // 초과하면 과잉 재고 및 폐기 위험을 표시한다.
        if (RecommendationOrderFormula.hasExpiryRisk(
                recommendedQuantity, consumption.shelfLifeConsumption())) {
            warnings.add(RecommendationWarning.EXPIRY_RISK);
        }

        // 반환한 경고 목록이 외부에서 변경되지 않도록 보호한다.
        return List.copyOf(warnings);
    }

    /**
     * 권장 발주량 계산에 필요한 기간별 소비량과 예상 가용재고다.
     * 유통기한이 설정되지 않은 경우 shelfLifeConsumption은 null이다.
     * 예상 가용재고는 최소 0으로 제한하고 부족분은 발주량에 이월하지 않는다.
     */
    record Consumption(
            Value coverageConsumption,
            Value leadTimeConsumption,
            Value beforeReceiptConsumption,
            Value availableStock,
            Value shelfLifeConsumption
    ) {

        /** 예상 가용재고가 음수이면 발주 계산에 사용할 값을 0으로 제한한다. */
        Consumption {

            // 현재고보다 입고 전 예상 소비량이 많아도 부족분을
            // 다음 발주량에 추가하지 않도록 예상 가용재고를 0으로 처리한다.
            if (availableStock.numerator().signum() < 0) {
                availableStock = Value.of(0);
            }

            // 입고 전 예상 소비량은 원래 값을 유지한다.
            // 실제 현재고와 비교해 품절 위험을 별도로 판단하기 위해서다.
        }

        /**
         * 별도의 당일 잔여 소비량 조정이 없는 경우 기존 계산 방식을 사용한다.
         * 지정한 시작일부터 입고 전날까지의 전체 예상 소비량을 합산한다.
         */
        static Consumption from(
                RecommendationForecast forecast,
                Settings settings,
                long currentStock,
                LocalDate expectedReceiptOn,
                LocalDate beforeReceiptStart,
                LocalDate leadTimeStart,
                Value coverageConsumption) {

            // 별도로 더할 잔여 소비량이 없으므로 0을 전달한다.
            return from(
                    forecast,
                    settings,
                    currentStock,
                    expectedReceiptOn,
                    beforeReceiptStart,
                    leadTimeStart,
                    coverageConsumption,
                    Value.of(0));
        }

        /**
         * 기간별 예상 소비량과 실제 현재고를 이용해 발주 계산 입력을 생성한다.
         * 입고 전 소비량은 품절 경고에도 사용하므로 원래 값을 유지한다.
         */
        static Consumption from(
                RecommendationForecast forecast,
                Settings settings,
                long currentStock,
                LocalDate expectedReceiptOn,
                LocalDate beforeReceiptStart,
                LocalDate leadTimeStart,
                Value coverageConsumption,
                Value remainingToday) {

            // 입고 전 소비 기간의 시작일부터 예정 입고일 전날까지 일수를 계산한다.
            // 예정 입고일은 커버 기간에 포함되므로 여기서는 제외한다.
            long beforeReceiptDays = ChronoUnit.DAYS.between(
                    beforeReceiptStart, expectedReceiptOn);

            // 음수 기간을 그대로 합산하면 잘못된 입력이 0일로 처리될 수 있다.
            if (beforeReceiptDays < 0) {
                throw new IllegalArgumentException(
                        "입고 전 소비 시작일은 예정 입고일보다 늦을 수 없습니다.");
            }

            // 오늘의 잔여 예상 소비량과 이후 날짜의 예상 소비량을 합산한다.
            // 오늘 이미 판매하거나 소비한 수량은 중복 차감하지 않는다.
            Value beforeReceiptConsumption = remainingToday.add(
                    forecast.periodDemand(
                            beforeReceiptStart,
                            Math.toIntExact(beforeReceiptDays)));

            // 실제 현재고에서 입고 전 예상 소비량만 차감한다.
            // 이미 발주했지만 입고되지 않은 수량은 포함하지 않는다.
            Value availableStock = Value.of(currentStock)
                    .add(beforeReceiptConsumption.negate());

            // 납품 소요량 기준 안전재고를 사용하는 경우에만
            // 설정된 납품 소요 기간의 예상 소비량을 계산한다.
            Value leadTimeConsumption = null;

            if (settings.safetyStockBasis()
                    == SafetyStockBasis.LEAD_TIME_CONSUMPTION_PERCENT) {

                leadTimeConsumption = forecast.periodDemand(
                        leadTimeStart,
                        settings.leadTimeDays());
            }

            // 유통기한이 설정된 품목만 입고일부터 해당 기간의 소비량을 계산한다.
            // 유통기한이 없으면 폐기 위험 판단 대상에서 제외한다.
            Value shelfLifeConsumption = null;

            if (settings.shelfLifeDays() != null) {
                shelfLifeConsumption = forecast.periodDemand(
                        expectedReceiptOn,
                        settings.shelfLifeDays());
            }

            // 간결 생성자에서 음수 가용재고를 0으로 보정한다.
            // 품절 경고를 위한 입고 전 예상 소비량은 그대로 전달한다.
            return new Consumption(
                    coverageConsumption,
                    leadTimeConsumption,
                    beforeReceiptConsumption,
                    availableStock,
                    shelfLifeConsumption);
        }


    }

    /**
     * 권장 발주량과 당시 계산 근거를 보관한다.
     * 예상량은 응답으로 변환하기 전까지 정확한 분수 형태를 유지한다.
     */
    record Result(
            Value coverageConsumption,
            Value availableStock,
            Value safetyStock,
            long recommendedQuantity,
            List<RecommendationWarning> warnings
    ) {}
}