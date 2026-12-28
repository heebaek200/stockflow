package com.stockflow.stockflow.inventory.service;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;

/** 경고 대상의 원본 중앙값과 화면 표시용 배수를 보관한다. */
record QuantityWarning(BigDecimal medianQuantity, BigDecimal multiple) {

    /** 실입고는 모든 기준 단위에서 중앙값의 3배 이상이면 경고한다. */
    static Optional<QuantityWarning> receipt(long quantity, List<BigDecimal> samples) {
        return compare(quantity, samples, 3);
    }

    /** 판매는 개수 단위이면서 10개 이상인 입력만 중앙값의 5배와 비교한다. */
    static Optional<QuantityWarning> sale(InventoryUnit unit, long quantity, List<BigDecimal> samples) {
        if (unit != InventoryUnit.EA || quantity < 10) return Optional.empty();
        return compare(quantity, samples, 5);
    }

    /** 최근 유효 표본을 수량순으로 정렬하고 판정이 끝난 뒤에만 표시 배수를 반올림한다. */
    private static Optional<QuantityWarning> compare(long quantity, List<BigDecimal> samples, int factor) {
        if (samples.size() < 5) return Optional.empty();

        List<BigDecimal> sorted = samples.stream().sorted().toList();
        int middle = sorted.size() / 2;
        BigDecimal median = sorted.get(middle);

        if (sorted.size() % 2 == 0) {
            median = median.add(sorted.get(middle - 1)).divide(BigDecimal.valueOf(2));
        }

        BigDecimal input = BigDecimal.valueOf(quantity);
        if (input.compareTo(median.multiply(BigDecimal.valueOf(factor))) < 0) return Optional.empty();

        return Optional.of(new QuantityWarning(median, input.divide(median, 1, RoundingMode.HALF_UP)));
    }
}