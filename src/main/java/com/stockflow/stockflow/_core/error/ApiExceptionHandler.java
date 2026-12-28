package com.stockflow.stockflow._core.error;

import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** 웹 계층의 예외를 공통 공개 응답으로 변환한다. */
@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> business(BusinessException exception) {
        ResponseEntity.BodyBuilder response = ResponseEntity.status(exception.code().status());
        if (exception.retryAfter() > 0) {
            response.header(HttpHeaders.RETRY_AFTER, Long.toString(exception.retryAfter()));
        }
        return response.body(ApiResponse.failure(exception.code(), exception.publicMessage(), List.of()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> invalidFields(MethodArgumentNotValidException exception) {
        List<ApiResponse.FieldError> errors = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> {
                    FieldErrorCode code = fieldCode(Objects.requireNonNullElse(error.getCode(), ""));
                    return new ApiResponse.FieldError(error.getField(), code, "입력값을 확인해 주세요.");
                })
                .distinct().toList();
        return error(ErrorCode.VALIDATION_FAILED, errors);
    }

    @ExceptionHandler(InvalidFieldException.class)
    public ResponseEntity<ApiResponse<Void>> invalidField(InvalidFieldException exception) {
        return error(ErrorCode.VALIDATION_FAILED, List.of(exception.error()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, HttpMediaTypeNotSupportedException.class,
            MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiResponse<Void>> invalidRequest(Exception ignored) {
        return error(ErrorCode.INVALID_REQUEST, List.of());
    }

    @ExceptionHandler({NoHandlerFoundException.class, NoResourceFoundException.class})
    public ResponseEntity<ApiResponse<Void>> notFound(Exception ignored) {
        return error(ErrorCode.RESOURCE_NOT_FOUND, List.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> unexpected(Exception exception) {
        log.error("Unexpected API failure type={}", exception.getClass().getSimpleName());
        return error(ErrorCode.INTERNAL_ERROR, List.of());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiResponse<Void>> methodNotAllowed(
            HttpRequestMethodNotSupportedException exception) {
        ResponseEntity.BodyBuilder response =
                ResponseEntity.status(ErrorCode.METHOD_NOT_ALLOWED.status());

        if (exception.getSupportedHttpMethods() != null
                && !exception.getSupportedHttpMethods().isEmpty()) {
            response.allow(exception.getSupportedHttpMethods().toArray(HttpMethod[]::new));
        }

        return response.body(ApiResponse.failure(ErrorCode.METHOD_NOT_ALLOWED, List.of()));
    }

    private static FieldErrorCode fieldCode(String constraint) {
        return switch (constraint) {
            case "NotBlank", "NotNull", "NotEmpty" -> FieldErrorCode.REQUIRED;
            case "Email", "Pattern" -> FieldErrorCode.INVALID_FORMAT;
            case "Size", "Min", "Max", "Positive" -> FieldErrorCode.OUT_OF_RANGE;
            default -> FieldErrorCode.INVALID_VALUE;
        };
    }

    private static ResponseEntity<ApiResponse<Void>> error(ErrorCode code, List<ApiResponse.FieldError> fields) {
        return ResponseEntity.status(code.status()).body(ApiResponse.failure(code, fields));
    }
}
