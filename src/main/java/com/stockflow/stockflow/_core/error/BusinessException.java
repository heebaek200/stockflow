package com.stockflow.stockflow._core.error;

/** 서비스의 업무 실패를 안전한 공개 오류 코드로 전달한다. */
public final class BusinessException extends RuntimeException {
    private final ErrorCode code;
    private final long retryAfter;
    private final String publicMessage;

    public BusinessException(ErrorCode code) {
        this(code, 0);
    }

    public BusinessException(ErrorCode code, long retryAfter) {
        this(code, retryAfter, code.message());
    }

    /** 요청별 조치 방법을 안내할 때만 정해진 공개 문구를 전달한다. */
    public static BusinessException conflict(String publicMessage) {
        return new BusinessException(ErrorCode.CONFLICT, 0, publicMessage);
    }

    public String publicMessage() {
        return publicMessage;
    }

    private BusinessException(ErrorCode code, long retryAfter, String publicMessage) {
        super(code.name());
        this.publicMessage = publicMessage;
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
