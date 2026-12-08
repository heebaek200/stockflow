package com.stockflow.stockflow.billing.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** PortOne 결제 조회 응답 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PortOnePaymentResponse(
        String id,
        String transactionId,
        String status,
        String storeId,
        String currency,
        Channel channel,
        Amount amount
) {

    /** 결제 채널 정보 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Channel(
            String key
    ) {
    }

    /** 결제 금액 정보 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Amount(
            Long total
    ) {
    }
}
