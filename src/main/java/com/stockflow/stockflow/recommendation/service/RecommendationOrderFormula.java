package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.recommendation.enums.SafetyStockBasis;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** 매장 이력 사용 기준과 권장 추가 발주량을 계산한다. */
final class RecommendationOrderFormula {

    /** 매장 소비 이력을 적용하기 위한 최소 실입고 횟수와 소비 관측일 수다. */
    static final int MIN_RECEIPT_COUNT = 10;
    static final int MIN_OBSERVED_DAYS = 7;

    private RecommendationOrderFormula() {}

    /** 같은 점포·품목의 실입고 횟수와 관측 일수가 모두 기준에 도달했는지 확인한다. */
    static boolean useStoreHistory(long receiptCount, long observedDays) {
        return receiptCount >= MIN_RECEIPT_COUNT && observedDays >= MIN_OBSERVED_DAYS;
    }

    /** 기존 소수 입력도 같은 발주량 계산식을 사용한다. */
    static long recommendedQuantity(BigDecimal coverageConsumption, BigDecimal safetyStock,
                                    BigDecimal availableStock, long minimumOrderQuantity, long orderMultiple) {
        return recommendedQuantity(decimal(coverageConsumption), decimal(safetyStock),
                decimal(availableStock), minimumOrderQuantity, orderMultiple);
    }

    /** 예상 소모량과 안전재고를 정확히 합산한 뒤 최종 발주량만 발주 단위로 올린다. */
    static long recommendedQuantity(Value coverageConsumption, Value safetyStock,
                                    Value availableStock, long minimumOrderQuantity, long orderMultiple) {
        Value additionalNeed = coverageConsumption.add(safetyStock).add(availableStock.negate());

        // 추가 필요량이 0 이하면 최소 주문 수량이 있어도 발주하지 않는다.
        if (additionalNeed.numerator().signum() <= 0) {
            return 0L;
        }

        BigDecimal denominator = additionalNeed.denominator();
        BigDecimal multiple = BigDecimal.valueOf(orderMultiple);

        // 추가 필요량과 최소 주문 수량을 같은 분모로 비교한 다음 발주 단위로 올린다.
        BigDecimal minimumNumerator = BigDecimal.valueOf(minimumOrderQuantity).multiply(denominator);
        BigDecimal rounded = additionalNeed.numerator().max(minimumNumerator)
                .divide(denominator.multiply(multiple), 0, RoundingMode.CEILING)
                .multiply(multiple);

        // 발주 단위 올림 결과가 64비트 정수 범위를 초과하면 산출을 중단한다.
        if (rounded.compareTo(BigDecimal.valueOf(Long.MAX_VALUE)) > 0) {
            throw new QuantityOverflow();
        }

        return rounded.longValueExact();
    }

    /** 발주량 범위 초과를 다른 산술 오류와 구분한다. */
    static final class QuantityOverflow extends ArithmeticException {}

    /** 품목 설정의 기준을 선택하고 안전재고 비율을 적용한다. */
    static Value safetyStock(SafetyStockBasis basis, BigDecimal rate,
                             Value dailyConsumption, Value leadTimeConsumption) {
        Value base = switch (basis) {
            case DAILY_CONSUMPTION_PERCENT -> dailyConsumption;
            case LEAD_TIME_CONSUMPTION_PERCENT -> leadTimeConsumption;
        };
        return base.multiply(decimal(rate));
    }

    /** 입고 전 예상 소모량이 실제 현재고를 넘으면 품절 위험으로 판단한다. */
    static boolean hasPreReceiptShortage(long currentStock, Value beforeReceiptConsumption) {
        return beforeReceiptConsumption.numerator().compareTo(
                beforeReceiptConsumption.denominator().multiply(BigDecimal.valueOf(currentStock))) > 0;
    }

    /** 올림한 권장량이 유통기한 내 예상 소모량보다 클 때 경고한다. */
    static boolean hasExpiryRisk(long recommendedQuantity, Value shelfLifeConsumption) {
        return shelfLifeConsumption != null
                && BigDecimal.valueOf(recommendedQuantity).multiply(shelfLifeConsumption.denominator())
                .compareTo(shelfLifeConsumption.numerator()) > 0;
    }

    /** 유한소수를 반올림 없이 계산에 넘긴다. */
    private static Value decimal(BigDecimal number) {
        return new Value(number, BigDecimal.ONE);
    }
}