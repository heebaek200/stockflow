package com.stockflow.stockflow.billing.dto;

import java.time.OffsetDateTime;

/** 결제 한 건으로 부여한 이용권 기간을 반환 */
public record EntitlementResponse(
        OffsetDateTime acquiredAt,
        OffsetDateTime startsAt,
        OffsetDateTime expiresAt
) {
}
