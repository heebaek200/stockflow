package com.stockflow.stockflow._core.error;

/** 서비스의 업무 실패를 안전한 공개 오류 코드로 전달한다. */
public final class BusinessException extends RuntimeException {
    private final ErrorCode code;
    private final long retryAfter;

    public BusinessException(ErrorCode code) {
        this(code, 0);
    }

    public BusinessException(ErrorCode code, long retryAfter) {
        super(code.name());
        this.code = code;
        this.retryAfter = retryAfter;
    }

    public ErrorCode code() {
        return code;
    }

    public long retryAfter() {
        return retryAfter;
    }
}
