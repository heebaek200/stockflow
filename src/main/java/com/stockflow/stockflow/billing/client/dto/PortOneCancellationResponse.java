package com.stockflow.stockflow.billing.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** PortOne 취소 요청 결과 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PortOneCancellationResponse(Cancellation cancellation) {

    /** 전액 취소 시도 결과 */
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
