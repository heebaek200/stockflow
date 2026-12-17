package com.stockflow.stockflow._core.pagination;

import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.PageRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class PaginationRequestTest {
    @Test
    void exposesTheDefaultQueryValues() {
        assertThat(PaginationRequest.DEFAULT_PAGE).isEqualTo("0");
        assertThat(PaginationRequest.DEFAULT_SIZE).isEqualTo("20");
    }

    @ParameterizedTest
    @CsvSource({"0, 1, 0", "2, 20, 40", "21474836, 1, 21474836", "21474836, 100, 2147483600"})
    void createsPageRequestAndOffset(int page, int size, long offset) {
        var pagination = new PaginationRequest(page, size);

        assertThat(pagination.page()).isEqualTo(page);
        assertThat(pagination.size()).isEqualTo(size);
        assertThat(pagination.toPageRequest()).isEqualTo(PageRequest.of(page, size));
        assertThat(pagination.offset()).isEqualTo(offset);
    }

    @ParameterizedTest
    @CsvSource({
            "-1, 20, page",
            "21474837, 1, page",
            "21474837, 100, page",
            "2147483648, 20, page",
            "9223372036854775807, 100, page",
            "0, 0, size",
            "0, 101, size",
            "0, 4294967316, size"
    })
    void rejectsOutOfRangeValuesBeforeNarrowing(long page, long size, String field) {
        assertThatExceptionOfType(InvalidFieldException.class)
                .isThrownBy(() -> new PaginationRequest(page, size))
                .satisfies(exception -> {
                    assertThat(exception.error().field()).isEqualTo(field);
                    assertThat(exception.error().code()).isEqualTo(FieldErrorCode.OUT_OF_RANGE);
                });
    }
}
