package com.stockflow.stockflow.billing.dto;

import java.util.List;

/** 점주 결제 내역과 페이지 정보를 반환 */
public record PaymentListResponse(
        List<PaymentResponse> items,
        int page,
        int size,
        long totalElements
) {
}
