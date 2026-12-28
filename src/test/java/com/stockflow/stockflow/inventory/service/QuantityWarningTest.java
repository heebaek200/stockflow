package com.stockflow.stockflow.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class QuantityWarningTest {

    /** 유효 표본이 다섯 건 미만이면 입력량과 관계없이 비교하지 않는다. */
    @Test
    void skipsInsufficientHistory() {
        for (int count = 0; count < 5; count++) {
            List<BigDecimal> samples = Collections.nCopies(count, BigDecimal.ONE);
            assertThat(QuantityWarning.receipt(Long.MAX_VALUE, samples)).isEmpty();
            assertThat(QuantityWarning.sale(InventoryUnit.EA, Long.MAX_VALUE, samples)).isEmpty();
        }
    }

    /** 표시 배수가 3.0으로 반올림되더라도 실제 3배 미만이면 경고하지 않는다. */
    @Test
    void comparesReceiptBeforeRounding() {
        List<BigDecimal> samples = Collections.nCopies(5, BigDecimal.valueOf(3000));
        assertThat(QuantityWarning.receipt(8999, samples)).isEmpty();
        assertThat(QuantityWarning.receipt(9000, samples).orElseThrow().multiple()).isEqualByComparingTo("3");
        assertThat(QuantityWarning.receipt(30000, samples).orElseThrow().multiple()).isEqualByComparingTo("10");
    }

    /** 입력 순서와 무관하게 가운데 두 수량의 평균을 그대로 판정에 사용한다. */
    @Test
    void preservesHalfUnitsForReceipts() {
        List<BigDecimal> samples = List.of(3001, 1, 5000, 3000, 2, 4000).stream()
                .map(BigDecimal::valueOf).toList();
        assertThat(QuantityWarning.receipt(9001, samples)).isEmpty();
        assertThat(QuantityWarning.receipt(9002, samples).orElseThrow().medianQuantity())
                .isEqualByComparingTo("3000.5");
    }

    /** 판매는 최소 10개와 중앙값 5배 조건을 동시에 충족해야 한다. */
    @ParameterizedTest
    @CsvSource({"1, 10", "3, 15"})
    void requiresBothSaleLimits(long median, long threshold) {
        List<BigDecimal> samples = Collections.nCopies(5, BigDecimal.valueOf(median));
        assertThat(QuantityWarning.sale(InventoryUnit.EA, threshold - 1, samples)).isEmpty();
        assertThat(QuantityWarning.sale(InventoryUnit.EA, threshold, samples)).isPresent();
    }

    /** 판매 중앙값 2.5개에서 12개는 통과하고 13개부터 경고한다. */
    @Test
    void preservesHalfUnitsForSales() {
        List<BigDecimal> samples = List.of(1, 2, 2, 3, 3, 4).stream().map(BigDecimal::valueOf).toList();
        assertThat(QuantityWarning.sale(InventoryUnit.EA, 12, samples)).isEmpty();
        QuantityWarning warning = QuantityWarning.sale(InventoryUnit.EA, 13, samples).orElseThrow();
        assertThat(warning.medianQuantity()).isEqualByComparingTo("2.5");
        assertThat(warning.multiple()).isEqualByComparingTo("5.2");
    }

    /** 중량과 부피 단위 판매에는 수량 경고를 적용하지 않는다. */
    @ParameterizedTest
    @EnumSource(value = InventoryUnit.class, names = {"G", "ML"})
    void skipsNonCountSales(InventoryUnit unit) {
        assertThat(QuantityWarning.sale(unit, 100, Collections.nCopies(5, BigDecimal.ONE))).isEmpty();
    }

    /** 64비트 최댓값 두 개를 더하거나 배수를 적용할 때도 오버플로가 없어야 한다. */
    @Test
    void handlesLargeQuantities() {
        List<BigDecimal> samples = Collections.nCopies(10, BigDecimal.valueOf(Long.MAX_VALUE));
        assertThat(QuantityWarning.receipt(Long.MAX_VALUE, samples)).isEmpty();
        assertThat(QuantityWarning.sale(InventoryUnit.EA, Long.MAX_VALUE, samples)).isEmpty();
    }
}
