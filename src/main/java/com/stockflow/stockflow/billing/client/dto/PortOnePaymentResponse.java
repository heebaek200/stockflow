package com.stockflow.stockflow.billing.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/** PortOne 결제 조회 응답 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PortOnePaymentResponse(
        String id,
        String transactionId,
        String status,
        String storeId,
        String currency,
        Channel channel,
        Amount amount,
        List<Cancellation> cancellations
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

    /** 결제 조회에 포함되는 취소 시도 이력 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Cancellation(
            String status,
            String id,
            String pgCancellationId,
            Long totalAmount,
            String reason,
            String requestedAt,
            String cancelledAt
    ) {
    }
}
