package com.stockflow.stockflow.billing.entity;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.entity.OwnerIdentity;
import com.stockflow.stockflow.billing.enums.PaymentFailureCode;
import com.stockflow.stockflow.billing.enums.PaymentProvider;
import com.stockflow.stockflow.billing.enums.PaymentStatus;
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
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 결제 테이블의 영속 상태를 관리 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "payment", uniqueConstraints = {
        @UniqueConstraint(
                name = "uq_payment_owner_id",
                columnNames = {"owner_id", "request_key"}
        ),
        @UniqueConstraint(
                name = "uq_payment_provider_code_provider_payment_id",
                columnNames = {"provider_code", "provider_payment_id"}
        )
})
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private OwnerIdentity owner;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "provider_code", nullable = false, length = 32)
    private PaymentProvider providerCode;

    @Column(name = "request_key", nullable = false, length = 100)
    private String requestKey;

    @Column(name = "merchant_order_id", nullable = false, unique = true, length = 64)
    private String merchantOrderId;

    @Column(name = "provider_payment_id", length = 200)
    private String providerPaymentId;

    @Column(name = "amount", nullable = false)
    private Long amount;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 32)
    private PaymentStatus status;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "failure_code", length = 32)
    private PaymentFailureCode failureCode;

    @Column(name = "requested_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime requestedAt;

    @Column(name = "approved_at", columnDefinition = "DATETIME(6)")
    private LocalDateTime approvedAt;


    public static Payment prepare(
            Owner owner,
            PaymentProvider providerCode,
            String requestKey,
            String merchantOrderId,
            long amount,
            LocalDateTime requestedAt
    ) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(providerCode, "providerCode");
        Objects.requireNonNull(requestKey, "requestKey");
        Objects.requireNonNull(merchantOrderId, "merchantOrderId");
        Objects.requireNonNull(requestedAt, "requestedAt");

        if (amount <= 0) {
            throw new IllegalArgumentException("결제 금액은 0보다 커야 합니다.");
        }

        Payment payment = new Payment();
        payment.owner = owner;
        payment.providerCode = providerCode;
        payment.requestKey = requestKey;
        payment.merchantOrderId = merchantOrderId;
        payment.amount = amount;
        payment.status = PaymentStatus.PENDING;
        payment.requestedAt = requestedAt;

        return payment;
    }

    /** PortOne에서 결제 성공을 확인한 후 결제 상태를 승인으로 변경 */
    public void approve(
            String providerPaymentId,
            LocalDateTime approvedAt
    ) {
        Objects.requireNonNull(approvedAt, "approvedAt");

        if (this.status != PaymentStatus.PENDING) {
            throw new BusinessException(ErrorCode.CONFLICT);
        }

        this.providerPaymentId = providerPaymentId;
        this.status = PaymentStatus.APPROVED;
        this.approvedAt = approvedAt;
        this.failureCode = null;
    }

    /** 결제 실패 또는 사용자 취소가 확정되면 실패 상태로 변경 */
    public void fail(PaymentFailureCode failureCode) {
        Objects.requireNonNull(failureCode, "failureCode");

        if (this.status != PaymentStatus.PENDING) {
            throw new BusinessException(ErrorCode.CONFLICT);
        }

        this.status = PaymentStatus.FAILED;
        this.failureCode = failureCode;
    }

}

