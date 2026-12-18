package com.stockflow.stockflow._core.validation;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * API 경로 변수와 조회 파라미터의 공통 입력값을 검증한다.
 * 페이지 검증은 기존 PaginationRequest가 담당한다.
 */
public final class RequestParameter {

    // 한국 업무일은 연도 4자리, 월과 일 2자리 형식만 허용한다.
    private static final Pattern BUSINESS_DATE_FORMAT =
            Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");

    private RequestParameter() {
    }

    /** 선택 날짜를 검증한다. 생략하면 해당 날짜 조건을 적용하지 않는다. */
    public static LocalDate parseDate(String value) {
        if (value == null) {
            return null;
        }
        return parseDate(value, () -> new BusinessException(ErrorCode.INVALID_REQUEST));
    }

    /** 날짜 형식과 달력 검사를 공유하되 실패 시 호출한 API의 오류 계약을 적용한다. */
    public static LocalDate parseDate(String value, Supplier<? extends RuntimeException> invalidDate) {
        // 2026-1-1처럼 자릿수가 맞지 않는 입력을 거절한다.
        if (value == null || !BUSINESS_DATE_FORMAT.matcher(value).matches()) {
            throw invalidDate.get();
        }

        try {
            // 윤년을 포함해 실제 달력에 존재하는 날짜인지 검사한다.
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw invalidDate.get();
        }
    }

    /** 기존 공통 오류 메시지를 사용하는 정수 입력 범위를 검사한다. */
    public static void requireRange(
            String field, long value, long minimum, long maximum) {

        requireRange(field, value, minimum, maximum,
                "입력값이 허용 범위를 벗어났습니다.");
    }

    /** API별 기존 오류 메시지를 유지하면서 정수 범위를 검사한다. */
    public static void requireRange(
            String field, long value, long minimum,
            long maximum, String message) {

        // 최솟값과 최댓값은 모두 허용 범위에 포함한다.
        if (value < minimum || value > maximum) {
            throw new InvalidFieldException(
                    field, FieldErrorCode.OUT_OF_RANGE, message);
        }
    }

    /** 리소스 ID는 1 이상의 64비트 정수만 허용한다. */
    public static void requirePositiveId(String field, long id) {
        requirePositiveId(field, id, "양의 ID를 입력해 주세요.");
    }

    /** 각 API의 기존 오류 메시지를 유지하며 리소스 ID를 검증한다. */
    public static void requirePositiveId(String field, long id, String message) {
        // 기존 정수 범위 검증을 재사용해 중복 구현을 방지한다.
        requireRange(field, id, 1, Long.MAX_VALUE, message);
    }
}
