package com.stockflow.stockflow.billing.dto;

import com.stockflow.stockflow.billing.enums.RefundStatus;

/** 환불 요청 결과를 API 계약 필드로 반환한다. */
public record RefundResponse(Long refundId, Long paymentId, RefundStatus status) {
}
