package com.stockflow.stockflow._core.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 조회 날짜와 경로 변수의 공통 검증이 기존 오류 계약을 유지하는지 확인한다. */
class RequestParameterTest {

    @ParameterizedTest
    @ValueSource(longs = {1, Long.MAX_VALUE})
    void acceptsPositiveResourceIdBoundaries(long id) {
        RequestParameter.requirePositiveId("lineId", id);
        RequestParameter.requirePositiveId("storeId", id, "양의 점포 ID를 입력해 주세요.");
    }

    @ParameterizedTest
    @ValueSource(longs = {Long.MIN_VALUE, -1, 0})
    void rejectsInvalidIdsWithOriginalMessages(long id) {
        // 같은 범위 오류라도 정정과 점포 API의 필드명과 안내 문구는 서로 다르다.
        InvalidFieldException line = assertThrows(InvalidFieldException.class,
                () -> RequestParameter.requirePositiveId("lineId", id));
        assertThat(line.error().field()).isEqualTo("lineId");
        assertThat(line.error().code()).isEqualTo(FieldErrorCode.OUT_OF_RANGE);
        assertThat(line.error().message()).isEqualTo("양의 ID를 입력해 주세요.");

        InvalidFieldException store = assertThrows(InvalidFieldException.class,
                () -> RequestParameter.requirePositiveId("storeId", id, "입력값을 확인해 주세요."));
        assertThat(store.error().field()).isEqualTo("storeId");
        assertThat(store.error().code()).isEqualTo(FieldErrorCode.OUT_OF_RANGE);
        assertThat(store.error().message()).isEqualTo("입력값을 확인해 주세요.");
    }

    @Test
    void omittedDateLeavesFilterUnset() {
        assertThat(RequestParameter.parseDate(null)).isNull();
    }

    @Test
    void acceptsLeapDay() {
        assertThat(RequestParameter.parseDate("2024-02-29")).isEqualTo(LocalDate.of(2024, 2, 29));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "2026-2-01", "2026-02-1", "2026-02-29", "2026-04-31",
            "2026-13-01", " 2026-01-01", "2026-01-01T00:00:00"})
    void rejectsMalformedOrImpossibleDate(String input) {
        // 생략한 날짜와 달리 빈 문자열은 형식 오류다.
        BusinessException failure = assertThrows(BusinessException.class,
                () -> RequestParameter.parseDate(input));
        assertThat(failure.code()).isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    @Test
    void acceptsBothIdBoundsAndZeroVersion() {
        RequestParameter.requireRange("storeId", 1, 1, Long.MAX_VALUE);
        RequestParameter.requireRange("storeId", Long.MAX_VALUE, 1, Long.MAX_VALUE);
        // 재고 버전은 ID와 달리 0부터 시작할 수 있다.
        RequestParameter.requireRange("afterVersion", 0, 0, Long.MAX_VALUE, "입력값을 확인해 주세요.");
    }

    @ParameterizedTest
    @ValueSource(longs = {Long.MIN_VALUE, -1, 0})
    void rejectsNonPositiveIdWithOriginalField(long value) {
        InvalidFieldException failure = assertThrows(InvalidFieldException.class,
                () -> RequestParameter.requireRange("receiptId", value, 1, Long.MAX_VALUE));
        assertThat(failure.error().field()).isEqualTo("receiptId");
        assertThat(failure.error().code()).isEqualTo(FieldErrorCode.OUT_OF_RANGE);
        assertThat(failure.error().message()).isEqualTo("입력값이 허용 범위를 벗어났습니다.");
    }

    @Test
    void preservesCustomRangeMessageAboveMaximum() {
        InvalidFieldException failure = assertThrows(InvalidFieldException.class,
                () -> RequestParameter.requireRange("quantity", 101, 0, 100, "100 이하로 입력해 주세요."));
        assertThat(failure.error().field()).isEqualTo("quantity");
        assertThat(failure.error().code()).isEqualTo(FieldErrorCode.OUT_OF_RANGE);
        assertThat(failure.error().message()).isEqualTo("100 이하로 입력해 주세요.");
    }
}
