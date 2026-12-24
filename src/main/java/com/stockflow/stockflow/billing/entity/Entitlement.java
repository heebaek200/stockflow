package com.stockflow.stockflow.billing.entity;

import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.entity.OwnerIdentity;
import com.stockflow.stockflow.billing.domain.EntitlementPeriod;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.Objects;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 이용권 테이블의 영속 상태를 관리 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "entitlement")
public class Entitlement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private OwnerIdentity owner;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id", nullable = false)
    private Payment payment;

    @Column(name = "acquired_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime acquiredAt;

    @Column(name = "starts_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime startsAt;

    @Column(name = "expires_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime expiresAt;


    /** 결제 한 건에 연결된 이용권을 생성 */
    public static Entitlement grant(
            Payment payment,
            EntitlementPeriod period
    ) {
        Objects.requireNonNull(payment, "payment");
        Objects.requireNonNull(period, "period");

        Entitlement entitlement = new Entitlement();

        entitlement.owner = payment.getOwner();
        entitlement.payment = payment;
        entitlement.acquiredAt = period.acquiredAt();
        entitlement.startsAt = period.startsAt();
        entitlement.expiresAt = period.expiresAt();

        return entitlement;
    }

}
