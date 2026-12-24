package com.stockflow.stockflow.inventory.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 실입고에서 사용하던 UUID 처리 규칙을 판매·출고에도 동일하게 적용한다. */
class StockRequestKeyTest {

    @Test
    void keepsRequestsWithoutHeaderCompatible() {
        assertThat(StockRequestKey.parse(null)).isNull();
    }

    @Test
    void normalizesUppercaseWithoutChangingTheKey() {
        assertThat(StockRequestKey.parse("ABCDEF12-3456-4789-ABCD-1234567890EF"))
                .isEqualTo("abcdef12-3456-4789-abcd-1234567890ef");
    }

    /** 빈 헤더와 UUID.fromString이 허용하는 축약형도 형식 오류로 거절한다. */
    @ParameterizedTest
    @ValueSource(strings = {"", " ", "1-2-3-4-5", "abcdef1234564789abcd1234567890ef",
            "abcdef12-3456-4789-abcd-1234567890eg"})
    void rejectsMalformedHeaderWithFieldError(String value) {
        InvalidFieldException failure = assertThrows(InvalidFieldException.class,
                () -> StockRequestKey.parse(value));
        assertThat(failure.error().field()).isEqualTo("Idempotency-Key");
        assertThat(failure.error().code()).isEqualTo(FieldErrorCode.INVALID_FORMAT);
    }
}
