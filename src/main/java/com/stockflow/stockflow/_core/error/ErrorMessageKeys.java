package com.stockflow.stockflow._core.error;

/** 고정 공개 메시지만 키로 연결한다. 임의 메시지·입력값을 키나 보간값으로 만들지 않는다. */
final class ErrorMessageKeys {
    private ErrorMessageKeys() {}

    static String error(String code, String message) {
        ErrorCode known;
        try { known=ErrorCode.valueOf(code); }
        catch (IllegalArgumentException | NullPointerException unknown) { return null; }
        if (!known.message().equals(message)) return null;
        return switch (known) {
            case INVALID_REQUEST -> "error.request.invalid";
            case VALIDATION_FAILED -> "validation.checkInput";
            case UNAUTHENTICATED -> "auth.login.required";
            case ACCESS_DENIED -> "auth.access.denied";
            case ENTITLEMENT_REQUIRED -> "billing.entitlement.required";
            case RESOURCE_NOT_FOUND -> "error.resource.notFound";
            case CONFLICT -> "error.state.conflict";
            case INTERNAL_ERROR -> "error.request.failed";
            case EMAIL_VERIFICATION_COOLDOWN -> "auth.emailVerification.wait";
            case EMAIL_VERIFICATION_INVALID -> "auth.emailVerification.invalid";
            case OWNER_EMAIL_DUPLICATE -> "auth.signup.emailAlreadyRegistered";
            case INVALID_CREDENTIALS -> "auth.login.invalid";
            case STAFF_LOGIN_ID_DUPLICATE -> "account.staff.loginIdAlreadyUsed";
            case CURRENT_PASSWORD_INVALID -> "account.password.currentInvalid";
            case INITIAL_STOCK_ALREADY_STARTED -> "inventory.initialStock.alreadyStarted";
            case INSUFFICIENT_STOCK -> "inventory.stock.insufficient";
            case STOCKTAKE_STALE -> "inventory.stocktake.stale";
            case PAYMENT_RESULT_UNCONFIRMED -> "billing.payment.unconfirmed";
            case REFUND_NOT_ELIGIBLE -> "billing.refund.notEligible";
            case BILLING_OPERATION_IN_PROGRESS -> "billing.operation.pending";
            case METHOD_NOT_ALLOWED -> "error.request.methodNotAllowed";
            case ITEM_UNIT_LOCKED -> "inventory.item.unitLocked";
        };
    }

    static String field(String message) {
        return switch (message) {
            case "입력값을 확인해 주세요." -> "validation.checkInput";
            case "선호 언어를 선택해 주세요." -> "account.language.required";
            case "지원하는 언어를 선택해 주세요." -> "account.language.unsupported";
            default -> null; // 별도 키가 없는 기존 상세 안내는 기존 message로 표시한다.
        };
    }
}
