package com.stockflow.stockflow.billing.repository;

import com.stockflow.stockflow.account.OwnerFixture;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.billing.dto.EntitlementExpiryCandidate;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** 이용권 유효성 조회가 기간과 성공 환불을 함께 반영하는지 검증한다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class EntitlementRepositoryTests {

    @Autowired
    private EntitlementRepository entitlements;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void findsOnlyCurrentEntitlementsWithoutSuccessfulRefunds() {
        LocalDateTime now = LocalDateTime.parse("2026-12-07T12:00:00");
        long activeOwnerId = insertOwner("active-owner");
        long pendingRefundOwnerId = insertOwner("pending-refund-owner");
        long failedRefundOwnerId = insertOwner("failed-refund-owner");
        long refundedOwnerId = insertOwner("refunded-owner");
        long expiredOwnerId = insertOwner("expired-owner");
        long futureOwnerId = insertOwner("future-owner");
        long noEntitlementOwnerId = insertOwner("no-entitlement-owner");

        insertEntitlement(activeOwnerId, "active-unrefunded", now.minusDays(1), now.plusDays(1), null);
        insertEntitlement(pendingRefundOwnerId, "active-pending-refund", now.minusDays(1), now.plusDays(1), "PENDING");
        insertEntitlement(failedRefundOwnerId, "active-failed-refund", now.minusDays(1), now.plusDays(1), "FAILED");
        insertEntitlement(refundedOwnerId, "active-succeeded-refund", now.minusDays(1), now.plusDays(1), "SUCCEEDED");
        insertEntitlement(expiredOwnerId, "expired", now.minusDays(2), now.minusDays(1), null);
        insertEntitlement(futureOwnerId, "future", now.plusDays(1), now.plusDays(2), null);

        assertThat(entitlements.existsActiveUnrefundedByOwnerId(activeOwnerId, now)).isTrue();
        assertThat(entitlements.existsActiveUnrefundedByOwnerId(pendingRefundOwnerId, now)).isTrue();
        assertThat(entitlements.existsActiveUnrefundedByOwnerId(failedRefundOwnerId, now)).isTrue();
        assertThat(entitlements.existsActiveUnrefundedByOwnerId(refundedOwnerId, now)).isFalse();
        assertThat(entitlements.existsActiveUnrefundedByOwnerId(expiredOwnerId, now)).isFalse();
        assertThat(entitlements.existsActiveUnrefundedByOwnerId(futureOwnerId, now)).isFalse();
        assertThat(entitlements.existsActiveUnrefundedByOwnerId(noEntitlementOwnerId, now)).isFalse();
    }

    /** 계정별 만료 예정은 성공 환불 건을 제외한 미래 만료 시각의 최댓값이다. */
    @Test
    void findsLatestFutureUnrefundedExpiryPerOwner() {
        LocalDateTime now = LocalDateTime.parse("2026-12-14T00:00:00");
        long ownerId = insertOwner("expiry-schedule-owner");
        long expiredOwnerId = insertOwner("expiry-schedule-expired-owner");
        LocalDateTime earlierExpiry = now.plusDays(10);
        LocalDateTime latestActiveExpiry = now.plusDays(20);
        insertEntitlement(ownerId, "expiry-early-" + UUID.randomUUID(), now.minusDays(1), earlierExpiry, null);
        insertEntitlement(ownerId, "expiry-latest-" + UUID.randomUUID(), now.minusDays(1), latestActiveExpiry, null);
        insertEntitlement(ownerId, "expiry-refunded-" + UUID.randomUUID(), now.minusDays(1), now.plusDays(30),
                "SUCCEEDED");
        insertEntitlement(expiredOwnerId, "expiry-expired-" + UUID.randomUUID(), now.minusDays(2),
                now.minusDays(1), null);

        assertThat(entitlements.findLatestFutureExpiresAtByOwner(now))
                .filteredOn(candidate -> candidate.ownerId() == ownerId)
                .containsExactly(new EntitlementExpiryCandidate(ownerId, latestActiveExpiry));
    }

    private long insertOwner(String prefix) {
        String email = prefix + "-" + UUID.randomUUID() + "@example.test";
        jdbc.update("""
                INSERT INTO owner (id, email, signup_method, password_hash, display_name, created_at, updated_at)
                VALUES (?, ?, 'EMAIL', 'test-hash', '테스트 점주', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, OwnerFixture.nextId(jdbc), email);
        return jdbc.queryForObject("SELECT id FROM owner WHERE email = ?", Long.class, email);
    }

    private void insertEntitlement(
            long ownerId, String requestKey, LocalDateTime startsAt, LocalDateTime expiresAt, String refundStatus) {
        LocalDateTime acquiredAt = startsAt.minusDays(1);
        jdbc.update("""
                INSERT INTO payment (
                    owner_id, provider_code, request_key, merchant_order_id, amount, status, requested_at, approved_at
                ) VALUES (?, 'KAKAOPAY', ?, ?, 9900, 'APPROVED', ?, ?)
                """, ownerId, requestKey, "order-" + UUID.randomUUID(), acquiredAt, acquiredAt);
        long paymentId = jdbc.queryForObject(
                "SELECT id FROM payment WHERE owner_id = ? AND request_key = ?", Long.class, ownerId, requestKey);
        jdbc.update("""
                INSERT INTO entitlement (owner_id, payment_id, acquired_at, starts_at, expires_at)
                VALUES (?, ?, ?, ?, ?)
                """, ownerId, paymentId, acquiredAt, startsAt, expiresAt);
        if (refundStatus != null) {
            jdbc.update("""
                    INSERT INTO refund (payment_id, request_key, portone_idempotency_key, amount, status, requested_at)
                    VALUES (?, ?, ?, 9900, ?, ?)
                    """, paymentId, "refund-" + UUID.randomUUID(),
                    "portone-refund-" + UUID.randomUUID(), refundStatus, acquiredAt);
        }
    }
}
