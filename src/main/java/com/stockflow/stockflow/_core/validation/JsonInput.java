package com.stockflow.stockflow._core.validation;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import java.math.BigDecimal;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * API 요청 JSON의 필수 여부, 자료형 및 허용 범위를 검증한다.
 * 업무별 입력 조건과 필드 간 관계는 각 도메인에서 검증한다.
 */
public final class JsonInput {

    // 정적 검증 메서드만 사용하므로 외부 인스턴스 생성을 제한한다.
    private JsonInput() {
    }

    /**
     * 필수 필드의 존재 여부와 명시적인 null 허용 여부를 검사한다.
     * nullable이 true여도 필드 자체를 생략할 수는 없다.
     */
    public static JsonNode required(
            JsonNode node, String field, boolean nullable, String message) {

        // 필드 누락과 명시적인 JSON null을 구분한다.
        if (node == null || node.isMissingNode()
                || (!nullable && node.isNull())) {
            throw new InvalidFieldException(
                    field, FieldErrorCode.REQUIRED, message);
        }

        return node;
    }

    /** 필수 정수의 최솟값과 64비트 정수 범위를 검사한다. */
    public static long integer(JsonNode node, String field, long minimum) {
        // 필수 입력값 누락과 null을 먼저 거절한다.
        required(node, field, false, "값을 입력해 주세요.");

        return integerInRange(node, field, minimum, Long.MAX_VALUE,
                "허용 범위의 정수를 입력해 주세요.");
    }

    /**
     * 필수 여부 검사가 끝난 JSON 정수의 자료형과 허용 범위를 검사한다.
     * 최솟값과 최댓값은 모두 허용 범위에 포함한다.
     */
    public static long integerInRange(
            JsonNode node, String field, long minimum,
            long maximum, String message) {

        // 문자열 숫자, 소수, Boolean 등의 암묵적인 정수 변환을 차단한다.
        if (node == null || !node.isIntegralNumber()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }

        // long으로 변환하기 전에 표현 가능한 범위인지 확인한다.
        if (!node.canConvertToLong()) {
            throw new InvalidFieldException(
                    field, FieldErrorCode.OUT_OF_RANGE, message);
        }

        long value = node.longValue();

        // 각 도메인에서 지정한 최솟값과 최댓값을 검사한다.
        if (value < minimum || value > maximum) {
            throw new InvalidFieldException(
                    field, FieldErrorCode.OUT_OF_RANGE, message);
        }

        return value;
    }

    /** JSON 객체인지 검사한다. 배열이나 문자열 등의 입력은 거절한다. */
    public static JsonNode object(JsonNode node) {
        if (node == null || !node.isObject()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        return node;
    }

    /** 지정된 필드만 받는 요청에서 객체가 아니거나 알 수 없는 필드가 있으면 거절한다. */
    public static void requireAllowedFields(JsonNode body, Set<String> allowed) {
        // 필수 필드의 누락 여부는 각 요청의 검증 순서에 따라 별도로 확인한다.
        if (!allowed.containsAll(object(body).propertyNames())) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
    }

    /** 필수 배열의 존재 여부와 JSON 자료형을 검사한다. */
    public static JsonNode requiredArray(
            JsonNode node, String field, String message) {

        // 필드 누락과 명시적인 null은 필수 입력 오류로 처리한다.
        required(node, field, false, message);

        // 배열 내부의 개수 제한과 업무 조건은 호출하는 도메인에서 검사한다.
        if (!node.isArray()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        return node;
    }

    /** 필수 문자열을 검사하고 형변환 없이 원본 문자열을 반환한다. */
    public static String requiredText(
            JsonNode node, String field, String message) {
        return requiredText(node, field, false, message);
    }

    /** 필드는 반드시 포함하고, 허용한 경우에만 명시적인 JSON null을 반환한다. */
    public static String requiredText(
            JsonNode node, String field, boolean nullable, String message) {
        required(node, field, nullable, message);
        return optionalText(node);
    }

    /** 누락과 명시적 null을 동일하게 처리하는 요청에서 문자열 자료형만 검사한다. */
    public static String optionalText(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }

        // 숫자와 Boolean이 문자열로 자동 변환되는 것을 방지한다.
        if (!node.isString()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }

        // 공백 제거, 길이 제한, 날짜 형식 등은 각 업무 계약에 따른다.
        return node.stringValue();
    }

    /** 필수 JSON 숫자를 암묵적인 문자열 변환 없이 BigDecimal로 반환한다. */
    public static BigDecimal requiredDecimal(
            JsonNode node, String field, String message) {

        required(node, field, false, message);

        // 문자열 숫자와 Boolean 등의 잘못된 자료형을 거절한다.
        if (!node.isNumber()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }

        // 비율의 허용 범위와 소수점 자릿수는 각 업무에서 검사한다.
        return node.decimalValue();
    }

    /**
     * 필수 문자열을 지정한 Enum으로 변환한다.
     * 등록되지 않은 Enum을 INVALID_REQUEST로 처리하는 API에서 사용한다.
     */
    public static <E extends Enum<E>> E requiredEnum(
            JsonNode node, String field, Class<E> type, String message) {

        // 숫자를 Enum 선언 순서로 자동 변환하지 않도록 문자열만 허용한다.
        String value = requiredText(node, field, message);

        try {
            // Enum에 선언된 이름과 정확히 일치하는 값만 허용한다.
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
    }

    /** 필수 Boolean 필드의 존재 여부와 JSON 자료형을 검사한다. */
    public static boolean requiredBoolean(
            JsonNode node, String field, String message) {

        required(node, field, false, message);
        return booleanValue(node);
    }

    /** 전달된 값은 반드시 JSON Boolean이어야 하며 명시적인 null도 형식 오류다. */
    public static boolean booleanValue(JsonNode node) {
        // 문자열 "true", "false"와 숫자 0, 1의 자동 변환을 차단한다.
        if (node == null || !node.isBoolean()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }

        return node.booleanValue();
    }
}
