package com.stockflow.stockflow._core.error;

/** API 오류의 공개 코드와 기본 메시지다. */
public enum ErrorCode {
    INVALID_REQUEST(400, "요청 형식이 올바르지 않습니다."),
    VALIDATION_FAILED(400, "입력값을 확인해 주세요."),
    UNAUTHENTICATED(401, "로그인이 필요합니다."),
    ACCESS_DENIED(403, "접근 권한이 없습니다."),
    ENTITLEMENT_REQUIRED(403, "이용권을 확인해 주세요."),
    RESOURCE_NOT_FOUND(404, "요청한 대상을 찾을 수 없습니다."),
    CONFLICT(409, "현재 상태에서 요청을 처리할 수 없습니다."),
    INTERNAL_ERROR(500, "요청을 처리하는 중 오류가 발생했습니다."),
    EMAIL_VERIFICATION_COOLDOWN(429, "잠시 뒤 인증 코드를 다시 요청해 주세요."),
    EMAIL_VERIFICATION_INVALID(400, "인증 코드 또는 이메일 확인 상태를 확인해 주세요."),
    OWNER_EMAIL_DUPLICATE(409, "이미 직접 가입한 이메일입니다."),
    INVALID_CREDENTIALS(401, "로그인 정보를 확인해 주세요."),
    STAFF_LOGIN_ID_DUPLICATE(409, "이미 사용 중인 점원 로그인 ID입니다."),
    CURRENT_PASSWORD_INVALID(400, "현재 비밀번호를 확인해 주세요."),
    OWNER_PASSWORD_ATTEMPTS_EXCEEDED(429, "현재 비밀번호 확인에 여러 번 실패했습니다. 15분 뒤 다시 시도해 주세요."),
    OWNER_WITHDRAWAL_ENTITLEMENT(409, "만료되지 않은 이용권이 있어 탈퇴할 수 없습니다."),
    OWNER_WITHDRAWAL_STORE_CONFIRMATION(409, "운영 중인 점포가 남아 있습니다. 그래도 계정을 삭제하시겠습니까?"),
    INITIAL_STOCK_ALREADY_STARTED(409, "이미 재고 기록이 있습니다. 실사로 수량을 확인해 주세요."),
    INSUFFICIENT_STOCK(409, "현재고가 부족합니다."),
    STOCKTAKE_STALE(409, "실사 중 재고가 변경되었습니다. 수량을 다시 확인해 주세요."),
    PAYMENT_RESULT_UNCONFIRMED(503, "결제사 결과를 확인할 수 없습니다. 같은 요청으로 다시 확인해 주세요."),
    REFUND_NOT_ELIGIBLE(409, "이 결제는 현재 환불 조건을 충족하지 않습니다."),
    BILLING_OPERATION_IN_PROGRESS(409, "앞선 결제 또는 환불 결과를 먼저 확인해 주세요."),
    METHOD_NOT_ALLOWED(405, "지원하지 않는 HTTP 메서드입니다."),
    ITEM_UNIT_LOCKED(409, "재고 이력이 있는 품목의 기준 단위는 변경할 수 없습니다.");

    private final int status;
    private final String message;

    ErrorCode(int status, String message) {
        this.status = status;
        this.message = message;
    }

    public int status() {
        return status;
    }

    public String message() {
        return message;
    }
}
