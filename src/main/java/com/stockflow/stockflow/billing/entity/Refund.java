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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 환불 테이블의 영속 상태를 관리한다. */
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

    // 구버전과 공존하는 동안 NULL을 허용한다. 최종 NOT NULL 및 UNIQUE는 마이그레이션이 관리한다.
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
}
