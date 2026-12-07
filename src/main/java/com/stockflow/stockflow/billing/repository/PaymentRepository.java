package com.stockflow.stockflow.billing.repository;

import com.stockflow.stockflow.billing.entity.Payment;
import com.stockflow.stockflow.billing.enums.PaymentProvider;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 결제의 기본 저장 및 조회를 제공한다. */
public interface PaymentRepository extends JpaRepository<Payment, Long> {

    // 점주의 동일한 결제 준비 요청을 조회
    @Query("""
            SELECT p
            FROM Payment p
            WHERE p.owner.id = :ownerId
              AND p.requestKey = :requestKey
            """)
    Optional<Payment> findByOwnerAndRequestKey(
            @Param("ownerId") Long ownerId,
            @Param("requestKey") String requestKey
    );

    // 점주 소유의 결제를 잠금 조회
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT p
            FROM Payment p
            WHERE p.id = :paymentId
              AND p.owner.id = :ownerId
            """)
    Optional<Payment> findByIdAndOwnerIdForUpdate(
            @Param("paymentId") Long paymentId,
            @Param("ownerId") Long ownerId
    );

    // 특정 점주의 처리 중인 결제를 조회
    @Query("""
            SELECT p
            FROM Payment p
            WHERE p.owner.id = :ownerId
              AND p.status = com.stockflow.stockflow.billing.enums.PaymentStatus.PENDING
            """)
    List<Payment> findPendingPayments(
            @Param("ownerId") Long ownerId
    );

    // PG사 거래 식별자로 결제를 조회
    @Query("""
            SELECT p
            FROM Payment p
            WHERE p.providerCode = :providerCode
              AND p.providerPaymentId = :providerPaymentId
            """)
    Optional<Payment> findByProviderPaymentId(
            @Param("providerCode") PaymentProvider providerCode,
            @Param("providerPaymentId") String providerPaymentId
    );

    // 점주의 결제 내역을 최신순으로 조회
    @Query("""
            SELECT p
            FROM Payment p
            WHERE p.owner.id = :ownerId
            ORDER BY p.requestedAt DESC, p.id DESC
            """)
    List<Payment> findAllByOwnerId(
            @Param("ownerId") Long ownerId
    );
}