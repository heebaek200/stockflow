package com.stockflow.stockflow.billing.service;

import com.stockflow.stockflow.billing.domain.EntitlementPeriod;
import com.stockflow.stockflow.billing.dto.CurrentEntitlementResponse;
import com.stockflow.stockflow.billing.dto.EntitlementResponse;
import com.stockflow.stockflow.billing.entity.Entitlement;
import com.stockflow.stockflow.billing.entity.Payment;
import com.stockflow.stockflow.billing.enums.EntitlementState;
import com.stockflow.stockflow.billing.repository.EntitlementRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

/** 이용권 기간을 부여하고 현재 이용권 상태를 계산 */
@Service
public class EntitlementService {

    private final EntitlementRepository entitlements;
    private final Clock clock;

    public EntitlementService(EntitlementRepository entitlements, Clock clock) {
        this.entitlements = entitlements;
        this.clock = clock;
    }

    /** 같은 결제에 이용권이 없을 때만 30일 기간을 생성 */
    @Transactional
    public Entitlement grantOnce(Payment payment, LocalDateTime acquiredAt) {
        if (payment.getId() == null) {
            throw new IllegalArgumentException("저장된 결제에만 이용권을 부여할 수 있습니다.");
        }

        return entitlements.findByPaymentId(payment.getId()).orElseGet(() -> {
            Long ownerId = payment.getOwner().getId();
            LocalDateTime latestUnexpiredExpiresAt = entitlements.findLatestUnexpiredExpiresAt(ownerId, acquiredAt);
            EntitlementPeriod period = EntitlementPeriod.grant(acquiredAt, latestUnexpiredExpiresAt);
            return entitlements.save(Entitlement.grant(payment, period));
        });
    }

    /** 이용권이 유효한 점주는 ACTIVE, 만료 이력이 있는 점주는 INACTIVE로 반환 */
    @Transactional(readOnly = true)
    public EntitlementState state(long ownerId) {
        LocalDateTime now = now();

        if (entitlements.existsActiveUnrefundedByOwnerId(ownerId, now)) {
            return EntitlementState.ACTIVE;
        }

        return entitlements.existsByOwnerId(ownerId)
                ? EntitlementState.INACTIVE
                : EntitlementState.NOT_PURCHASED;
    }

    /** 현재 이용권 상태와 환불되지 않은 기간의 최종 만료 시각을 반환 */
    @Transactional(readOnly = true)
    public CurrentEntitlementResponse current(long ownerId) {
        LocalDateTime now = now();
        LocalDateTime finalExpiresAt = entitlements.findLatestUnexpiredExpiresAt(ownerId, now);
        return new CurrentEntitlementResponse(
                state(ownerId),
                offset(finalExpiresAt)
        );
    }

    /** 미래에 시작하는 기간을 포함해 환불되지 않은 미만료 이용권을 확인한다. */
    @Transactional(readOnly = true)
    public boolean hasUnexpiredEntitlement(long ownerId) {
        return entitlements.findLatestUnexpiredExpiresAt(ownerId, now()) != null;
    }

    /** 결제 응답에 포함할 해당 결제의 이용권 기간을 조회 */
    @Transactional(readOnly = true)
    public EntitlementResponse responseFor(Payment payment) {
        return entitlements.findByPaymentId(payment.getId())
                .map(this::responseFor)
                .orElse(null);
    }

    /** 이미 조회된 이용권을 결제 응답 DTO로 변환 */
    public EntitlementResponse responseFor(Entitlement entitlement) {
        return new EntitlementResponse(
                offset(entitlement.getAcquiredAt()),
                offset(entitlement.getStartsAt()),
                offset(entitlement.getExpiresAt()));
    }

    /** 환불되지 않은 이용권 중 시작 시각이 가장 늦은 이용권을 반환 */
    @Transactional(readOnly = true)
    public Entitlement latestUnrefunded(long ownerId) {
        List<Entitlement> latest = entitlements.findLatestUnrefundedByOwnerId(ownerId, PageRequest.of(0, 1));
        return latest.isEmpty() ? null : latest.getFirst();
    }

    /** 현재 시각을 저장 규칙인 UTC LocalDateTime으로 변환 */
    public LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private static OffsetDateTime offset(LocalDateTime value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }

    public boolean hasActiveUnrefundedEntitlement(long ownerId, LocalDateTime now) {
        return entitlements.existsActiveUnrefundedByOwnerId(ownerId, now);
    }
}
