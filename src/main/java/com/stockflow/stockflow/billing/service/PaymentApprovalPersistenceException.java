package com.stockflow.stockflow.billing.service;

/** PortOne 결제가 승인된 뒤 내부 저장이 실패했음을 API 계층에 알린다. */
public class PaymentApprovalPersistenceException extends RuntimeException {
    private final long ownerId;
    private final long paymentId;

    public PaymentApprovalPersistenceException(long ownerId, long paymentId, Throwable cause) {
        super("결제 승인 후 내부 저장에 실패했습니다.", cause);
        this.ownerId = ownerId;
        this.paymentId = paymentId;
    }

    public long ownerId() {
        return ownerId;
    }

    public long paymentId() {
        return paymentId;
    }
}
