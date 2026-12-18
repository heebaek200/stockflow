package com.stockflow.stockflow._core.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** JSON 자료형과 값의 범위를 구분하고 호출자가 전달한 필드 경로를 보존한다. */
class JsonInputTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String FIELD = "items[1].quantity";

    private enum Mode { DAILY }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void keepsBothBooleanValues(boolean value) {
        // false도 명시적으로 입력한 값이므로 누락으로 처리하지 않는다.
        assertThat(JsonInput.requiredBoolean(JSON.readTree(Boolean.toString(value)), "closed", "필수"))
                .isEqualTo(value);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"true\"", "\"false\"", "0", "1", "[]", "{}"})
    void rejectsBooleanCoercion(String input) {
        BusinessException failure = assertThrows(BusinessException.class,
                () -> JsonInput.requiredBoolean(JSON.readTree(input), "closed", "필수"));
        assertThat(failure.code()).isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"closed\":null}"})
    void missingOrNullBooleanIsRequired(String input) {
        JsonNode body = JSON.readTree(input);
        InvalidFieldException failure = assertThrows(InvalidFieldException.class,
                () -> JsonInput.requiredBoolean(body.get("closed"), "closed", "필수"));
        assertThat(failure.error().field()).isEqualTo("closed");
        assertThat(failure.error().code()).isEqualTo(FieldErrorCode.REQUIRED);
    }

    @Test
    void acceptsJsonNumbersAndExactEnumName() {
        // 비율 범위와 자릿수 제한은 공통 숫자 검증 이후에 도메인이 판단한다.
        assertThat(JsonInput.requiredDecimal(JSON.readTree("0.125"), "rate", "필수"))
                .isEqualByComparingTo("0.125");
        assertThat(JsonInput.requiredDecimal(JSON.readTree("1"), "rate", "필수"))
                .isEqualByComparingTo("1");
        assertThat(JsonInput.requiredEnum(JSON.readTree("\"DAILY\""), "mode", Mode.class, "필수"))
                .isEqualTo(Mode.DAILY);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"0.25\"", "false", "[]", "{}"})
    void rejectsNonNumericDecimal(String input) {
        BusinessException failure = assertThrows(BusinessException.class,
                () -> JsonInput.requiredDecimal(JSON.readTree(input), "rate", "필수"));
        assertThat(failure.code()).isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "\"0\"", "\"daily\"", "\"UNKNOWN\"", "\" DAILY \"", "true"})
    void rejectsEnumOrdinalAndNonExactNames(String input) {
        // Enum 이름만 허용하며 대소문자와 공백을 임의로 보정하지 않는다.
        BusinessException failure = assertThrows(BusinessException.class,
                () -> JsonInput.requiredEnum(JSON.readTree(input), "mode", Mode.class, "필수"));
        assertThat(failure.code()).isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    @Test
    void checksPresenceBeforeDecimalOrEnumType() {
        InvalidFieldException rate = assertThrows(InvalidFieldException.class,
                () -> JsonInput.requiredDecimal(JSON.readTree("null"), "rate", "필수"));
        assertThat(rate.error().field()).isEqualTo("rate");
        assertThat(rate.error().code()).isEqualTo(FieldErrorCode.REQUIRED);
        InvalidFieldException mode = assertThrows(InvalidFieldException.class,
                () -> JsonInput.requiredEnum(null, "mode", Mode.class, "필수"));
        assertThat(mode.error().field()).isEqualTo("mode");
        assertThat(mode.error().code()).isEqualTo(FieldErrorCode.REQUIRED);
    }

    @Test
    void preservesObjectEmptyArrayAndUntrimmedText() {
        // 빈 배열 허용 여부와 문자열 공백 처리는 요청별로 결정한다.
        JsonNode body = JSON.readTree("{\"items\":[],\"name\":\" 123 \"}");
        assertThat(JsonInput.object(body)).isSameAs(body);
        assertThat(JsonInput.requiredArray(body.get("items"), "items", "필수"))
                .isSameAs(body.get("items"));
        assertThat(JsonInput.requiredText(body.get("name"), "name", "필수")).isEqualTo(" 123 ");
    }

    @Test
    void missingArrayAndExplicitNullTextKeepFieldErrors() {
        InvalidFieldException array = assertThrows(InvalidFieldException.class,
                () -> JsonInput.requiredArray(null, "items", "필수"));
        assertThat(array.error().field()).isEqualTo("items");
        assertThat(array.error().code()).isEqualTo(FieldErrorCode.REQUIRED);
        InvalidFieldException text = assertThrows(InvalidFieldException.class,
                () -> JsonInput.requiredText(JSON.readTree("null"), "name", "필수"));
        assertThat(text.error().field()).isEqualTo("name");
        assertThat(text.error().code()).isEqualTo(FieldErrorCode.REQUIRED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"123", "false", "true"})
    void rejectsScalarsInsteadOfObjectArrayOrText(String input) {
        JsonNode node = JSON.readTree(input);
        assertThat(assertThrows(BusinessException.class, () -> JsonInput.object(node)).code())
                .isEqualTo(ErrorCode.INVALID_REQUEST);
        assertThat(assertThrows(BusinessException.class,
                () -> JsonInput.requiredArray(node, "items", "필수")).code()).isEqualTo(ErrorCode.INVALID_REQUEST);
        assertThat(assertThrows(BusinessException.class,
                () -> JsonInput.requiredText(node, "name", "필수")).code()).isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    @Test
    void nullableStillRequiresPresence() {
        JsonNode body = JSON.readTree("{\"quantity\":null}");
        // get과 path는 누락된 필드를 각각 Java null과 MissingNode로 표현한다.
        assertRequired(body.get("absent"), true);
        assertRequired(body.path("absent"), true);
        assertRequired(body.get("quantity"), false);
        JsonNode explicitNull = body.get("quantity");
        assertThat(JsonInput.required(explicitNull, FIELD, true, "필수")).isSameAs(explicitNull);
    }

    private static void assertRequired(JsonNode node, boolean nullable) {
        InvalidFieldException failure = assertThrows(InvalidFieldException.class,
                () -> JsonInput.required(node, FIELD, nullable, "필수"));
        assertThat(failure.error().field()).isEqualTo(FIELD);
        assertThat(failure.error().code()).isEqualTo(FieldErrorCode.REQUIRED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"1\"", "1.0", "1e2", "true", "[]", "{}"})
    void rejectsImplicitConversions(String input) {
        BusinessException failure = assertThrows(BusinessException.class,
                () -> JsonInput.integer(JSON.readTree(input), FIELD, 0));
        assertThat(failure.code()).isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    @Test
    void acceptsInclusiveBounds() {
        assertThat(JsonInput.integer(JSON.readTree("0"), FIELD, 0)).isZero();
        assertThat(JsonInput.integer(JSON.readTree("9223372036854775807"), FIELD, 1))
                .isEqualTo(Long.MAX_VALUE);
        assertThat(JsonInput.integerInRange(JSON.readTree("-9223372036854775808"),
                FIELD, Long.MIN_VALUE, Long.MAX_VALUE, "범위")).isEqualTo(Long.MIN_VALUE);
        assertThat(JsonInput.integerInRange(JSON.readTree("32767"), FIELD, 1, Short.MAX_VALUE, "범위"))
                .isEqualTo(Short.MAX_VALUE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "32768", "-9223372036854775809", "9223372036854775808"})
    void rejectsOverflowAndPreservesArrayIndex(String input) {
        InvalidFieldException failure = assertThrows(InvalidFieldException.class,
                () -> JsonInput.integerInRange(JSON.readTree(input), FIELD, 1, Short.MAX_VALUE, "범위"));
        assertThat(failure.error().field()).isEqualTo(FIELD);
        assertThat(failure.error().code()).isEqualTo(FieldErrorCode.OUT_OF_RANGE);
    }
}
