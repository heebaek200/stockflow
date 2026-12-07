package com.stockflow.stockflow.billing.dto;

import com.stockflow.stockflow.billing.enums.PaymentFailureCode;
import com.stockflow.stockflow.billing.enums.PaymentProvider;
import com.stockflow.stockflow.billing.enums.PaymentStatus;
import com.stockflow.stockflow.billing.enums.RefundStatus;

/** 결제 상태와 연결된 이용권·환불 조회 정보를 반환 */
public record PaymentResponse(
        Long paymentId,
        PaymentProvider provider,
        Long amount,
        PaymentStatus status,
        PaymentFailureCode failureCode,
        EntitlementResponse entitlement,
        RefundStatus refundStatus,
        boolean refundable
) {
}
