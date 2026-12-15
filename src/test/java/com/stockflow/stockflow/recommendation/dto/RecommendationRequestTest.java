package com.stockflow.stockflow.recommendation.dto;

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
import tools.jackson.databind.json.JsonMapper;

/** 실제 JSON 숫자와 문자열의 차이 및 한국 업무일 입력 경계를 검증한다. */
class RecommendationRequestTest {
    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void acceptsLongMaxAndLeapDay() {
        RecommendationRequest request = parse("""
                {"itemId":9223372036854775807,"expectedReceiptOn":"2028-02-29"}
                """);
        assertThat(request.itemId()).isEqualTo(Long.MAX_VALUE);
        assertThat(request.expectedReceiptOn()).isEqualTo(LocalDate.of(2028, 2, 29));
    }

    @Test
    void reportsTheMissingOrNullField() {
        assertField("{}", "itemId", FieldErrorCode.REQUIRED);
        assertField("{\"itemId\":null}", "itemId", FieldErrorCode.REQUIRED);
        assertField("{\"itemId\":1}", "expectedReceiptOn", FieldErrorCode.REQUIRED);
        assertField("{\"itemId\":1,\"expectedReceiptOn\":null}", "expectedReceiptOn", FieldErrorCode.REQUIRED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "null", "{\"itemId\":\"1\"}", "{\"itemId\":1.0}",
            "{\"itemId\":true}", "{\"itemId\":1,\"expectedReceiptOn\":20280229}"})
    void rejectsWrongJsonTypes(String json) {
        BusinessException failure = assertThrows(BusinessException.class, () -> parse(json));
        assertThat(failure.code()).isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "9223372036854775808"})
    void rejectsIdsOutsidePositiveLongRange(String id) {
        assertField("{\"itemId\":" + id + "}", "itemId", FieldErrorCode.OUT_OF_RANGE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2027-02-29", "2028-04-31", "2028-2-09", "2028-03-01T00:00:00Z"})
    void rejectsImpossibleDatesAndNonDateFormats(String date) {
        assertField("""
                {"itemId":1,"expectedReceiptOn":"%s"}
                """.formatted(date), "expectedReceiptOn", FieldErrorCode.INVALID_FORMAT);
    }

    private RecommendationRequest parse(String json) {
        return RecommendationRequest.parse(mapper.readTree(json));
    }

    /** 화면에서 올바른 입력란에 오류를 표시할 수 있도록 필드명까지 확인한다. */
    private void assertField(String json, String field, FieldErrorCode code) {
        InvalidFieldException failure = assertThrows(InvalidFieldException.class, () -> parse(json));
        assertThat(failure.error().field()).isEqualTo(field);
        assertThat(failure.error().code()).isEqualTo(code);
    }
}
