package com.stockflow.stockflow._core.error;

import java.util.List;
import org.slf4j.MDC;

/** HTTP 응답 상태와 본문을 같은 상태 값으로 표현하는 공통 DTO다. */
public record ApiResponse<T>(int status,
                             String code,
                             String message,
                             T data,
                             List<FieldError> errors,
                             String traceId) {

    /** 하나의 입력 위치에 대응하는 안전한 오류 정보다. */
    public record FieldError(String field, FieldErrorCode code, String message) {}

    /** 지정된 성공 상태의 응답을 생성한다. */
    public static <T> ApiResponse<T> success(int status, T data) {
        return new ApiResponse<>(status, "SUCCESS", "요청을 처리했습니다.", data, List.of(), MDC.get("traceId"));
    }

    /** 공개 오류 코드와 오류 항목을 사용해 실패 응답을 생성한다. */
    public static ApiResponse<Void> failure(ErrorCode code, List<FieldError> errors) {
        return failure(code, code.message(), errors);
    }

    /** 예외 내부 메시지 대신 서비스가 지정한 공개 안내만 노출한다. */
    static ApiResponse<Void> failure(ErrorCode code, String publicMessage, List<FieldError> errors) {
        return new ApiResponse<>(code.status(), code.name(), publicMessage, null, errors, MDC.get("traceId"));
    }
}
