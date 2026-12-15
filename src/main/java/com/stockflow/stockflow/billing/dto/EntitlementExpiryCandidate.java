package com.stockflow.stockflow.billing.dto;

import java.time.LocalDateTime;

/** 계정별 최종 미환불 이용권 만료 시각이다. 저장 시각은 UTC다. */
public record EntitlementExpiryCandidate(long ownerId, LocalDateTime finalExpiresAt) {
}
