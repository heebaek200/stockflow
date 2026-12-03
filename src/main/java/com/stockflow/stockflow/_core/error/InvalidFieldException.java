package com.stockflow.stockflow._core.error;

/** Bean Validation 밖의 필드 검사를 공통 입력 오류로 표현한다. */
public final class InvalidFieldException extends RuntimeException {
    private final ApiResponse.FieldError error;

    public InvalidFieldException(String field, FieldErrorCode code, String message) {
        super(code.name());
        this.error = new ApiResponse.FieldError(field, code, message);
    }

    public ApiResponse.FieldError error() {
        return error;
    }
}
