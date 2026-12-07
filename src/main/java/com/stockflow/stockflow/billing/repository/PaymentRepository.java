package com.stockflow.stockflow.billing.repository;

import com.stockflow.stockflow.billing.entity.Payment;
import com.stockflow.stockflow.billing.enums.PaymentProvider;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 결제의 기본 저장 및 조회를 제공 */
public interface PaymentRepository extends JpaRepository<Payment, Long> {

    /** 같은 점주의 준비 키에 해당하는 결제를 잠금 조회 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT p
            FROM Payment p
            WHERE p.owner.id = :ownerId
              AND p.requestKey = :requestKey
            """)
    Optional<Payment> findByOwnerAndRequestKeyForUpdate(
            @Param("ownerId") Long ownerId,
            @Param("requestKey") String requestKey
    );

    /** 점주의 동일한 결제 준비 요청을 조회 */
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

    /** 점주 소유의 결제를 잠금 조회 */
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

    /** 결제 목록·상세에서 점주 소유 여부를 확인 */
    Optional<Payment> findByIdAndOwner_Id(Long paymentId, Long ownerId);

    /** PG사 거래 식별자로 결제를 조회 */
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

    /** 점주의 결제 내역을 요청 시각과 ID의 내림차순으로 페이지 조회 */
    Page<Payment> findAllByOwner_IdOrderByRequestedAtDescIdDesc(
            Long ownerId,
            Pageable pageable
    );
}
