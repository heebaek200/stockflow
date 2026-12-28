package com.stockflow.stockflow._core.error;

import java.util.List;
import java.util.Map;
import com.fasterxml.jackson.annotation.JsonInclude;
import org.slf4j.MDC;

/** HTTP 응답 상태와 본문을 같은 상태 값으로 표현하는 공통 DTO다. */
public record ApiResponse<T>(int status,
                             String code,
                             String message,
                             T data,
                             List<FieldError> errors,
                             String traceId,
                             @JsonInclude(JsonInclude.Include.NON_NULL) String messageKey,
                             @JsonInclude(JsonInclude.Include.NON_NULL) Map<String, Object> messageArgs) {

    /** 기존 생성 경로를 유지하고 입력값을 보간값으로 복사하지 않는다. */
    public ApiResponse(int status, String code, String message, T data, List<FieldError> errors, String traceId) {
        this(status,code,message,data,errors,traceId,ErrorMessageKeys.error(code,message),
                status>=400 ? Map.of() : null);
    }

    /** 하나의 입력 위치에 대응하는 안전한 오류 정보다. */
    public record FieldError(String field, FieldErrorCode code, String message,
                             @JsonInclude(JsonInclude.Include.NON_NULL) String messageKey,
                             Map<String, Object> messageArgs) {
        public FieldError(String field, FieldErrorCode code, String message) {
            this(field,code,message,ErrorMessageKeys.field(message),Map.of());
        }
    }

    /** 지정된 성공 상태의 응답을 생성한다. */
    public static <T> ApiResponse<T> success(int status, T data) {
        return new ApiResponse<>(status, "SUCCESS", "요청을 처리했습니다.", data, List.of(), MDC.get("traceId"));
    }

    /** 공개 오류 코드와 오류 항목을 사용해 실패 응답을 생성한다. */
    public static ApiResponse<Void> failure(ErrorCode code, List<FieldError> errors) {
        return new ApiResponse<>(code.status(), code.name(), code.message(), null, errors, MDC.get("traceId"));
    }
}
