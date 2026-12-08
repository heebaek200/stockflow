package com.stockflow.stockflow.billing.dto;

import com.stockflow.stockflow.billing.enums.EntitlementState;
import java.time.OffsetDateTime;

/** 현재 이용권 상태와 유효 이용권의 최종 만료 시각을 반환 */
public record CurrentEntitlementResponse(
        EntitlementState state,
        OffsetDateTime finalExpiresAt
) {
}
