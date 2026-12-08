package com.stockflow.stockflow.billing.dto;

import com.stockflow.stockflow.billing.enums.PaymentProvider;
import com.stockflow.stockflow.billing.enums.PaymentStatus;

public record PaymentPrepareResponse(
        Long paymentId,
        PaymentProvider provider,
        Long amount,
        PaymentStatus status,
        Checkout checkout
) {

    /** PortOne SDK 결제창 호출에 필요한 정보를 전달 */
    public record Checkout(
            String storeId,
            String channelKey,
            String paymentId,
            String orderName,
            Long totalAmount,
            String currency,
            String payMethod
    ) {
    }
}
