package com.stockflow.stockflow.billing.entity;

import com.stockflow.stockflow.billing.enums.RefundStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 환불 테이블의 영속 상태를 관리 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "refund", uniqueConstraints = {
        @UniqueConstraint(name = "uq_refund_payment_id", columnNames = {"payment_id", "request_key"})
})
public class Refund {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id", nullable = false)
    private Payment payment;

    @Column(name = "request_key", nullable = false, length = 100)
    private String requestKey;

    // 구버전과 공존하는 동안 NULL을 허용 최종 NOT NULL 및 UNIQUE는 마이그레이션이 관리
    @Column(name = "portone_idempotency_key", length = 100)
    private String portOneIdempotencyKey;

    @Column(name = "provider_refund_id", length = 128)
    private String providerRefundId;

    @Column(name = "amount", nullable = false)
    private Long amount;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 32)
    private RefundStatus status;

    @Column(name = "requested_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime requestedAt;

    @Column(name = "resolved_at", columnDefinition = "DATETIME(6)")
    private LocalDateTime resolvedAt;

    /** 새 환불 시도는 외부 처리 전 PENDING으로 저장한다. */
    public static Refund pending(Payment payment, String requestKey, String portOneIdempotencyKey,
                                 long amount, LocalDateTime requestedAt) {
        Objects.requireNonNull(payment, "payment");
        Objects.requireNonNull(requestKey, "requestKey");
        Objects.requireNonNull(portOneIdempotencyKey, "portOneIdempotencyKey");
        Objects.requireNonNull(requestedAt, "requestedAt");
        if (amount <= 0) throw new IllegalArgumentException("환불 금액은 0보다 커야 합니다.");

        Refund refund = new Refund();
        refund.payment = payment;
        refund.requestKey = requestKey;
        refund.portOneIdempotencyKey = portOneIdempotencyKey;
        refund.amount = amount;
        refund.status = RefundStatus.PENDING;
        refund.requestedAt = requestedAt;
        return refund;
    }

    /** PortOne에서 이 취소 시도를 식별할 수 있도록 반환된 ID를 기록한다. */
    public void rememberProviderRefundId(String providerRefundId) {
        requirePending();
        this.providerRefundId = providerRefundId;
    }

    /** 전액 취소 성공이 확인된 경우에만 환불을 확정한다. */
    public void succeed(String providerRefundId, LocalDateTime resolvedAt) {
        resolve(RefundStatus.SUCCEEDED, providerRefundId, resolvedAt);
    }

    /** PortOne에서 이 시도의 확정 실패를 확인하면 이용권은 그대로 둔다. */
    public void fail(String providerRefundId, LocalDateTime resolvedAt) {
        resolve(RefundStatus.FAILED, providerRefundId, resolvedAt);
    }

    private void resolve(RefundStatus result, String providerRefundId, LocalDateTime resolvedAt) {
        requirePending();
        this.status = result;
        this.providerRefundId = providerRefundId == null ? this.providerRefundId : providerRefundId;
        this.resolvedAt = Objects.requireNonNull(resolvedAt, "resolvedAt");
    }

    private void requirePending() {
        if (status != RefundStatus.PENDING) {
            throw new BusinessException(ErrorCode.CONFLICT);
        }
    }
}
