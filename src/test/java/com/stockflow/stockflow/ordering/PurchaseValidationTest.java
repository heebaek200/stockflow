package com.stockflow.stockflow.ordering;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.ordering.service.PurchaseValidation;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class PurchaseValidationTest {
    @Test
    void duplicateItemsAndInvalidRangesAreRejected() {
        assertThatThrownBy(() -> PurchaseValidation.order(LocalDate.of(2026, 1, 1), List.of(1L, 1L), List.of(1L, 2L)))
                .isInstanceOf(InvalidFieldException.class);
        assertThatThrownBy(() -> PurchaseValidation.order(LocalDate.of(2026, 1, 1), List.of(1L), List.of(0L)))
                .isInstanceOf(InvalidFieldException.class);
    }
}
