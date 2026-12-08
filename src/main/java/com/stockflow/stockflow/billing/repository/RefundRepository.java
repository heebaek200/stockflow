package com.stockflow.stockflow.billing.repository;

import com.stockflow.stockflow.billing.entity.Refund;
import com.stockflow.stockflow.billing.enums.RefundStatus;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

/** 환불의 기본 저장 및 조회를 제공 */
public interface RefundRepository extends JpaRepository<Refund, Long> {

    /** 같은 결제의 재전송된 요청 키를 잠금 조회한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select r from Refund r
            where r.payment.id = :paymentId and r.requestKey = :requestKey
            """)
    Optional<Refund> findByPaymentAndRequestKeyForUpdate(
            @Param("paymentId") Long paymentId,
            @Param("requestKey") String requestKey
    );

    /** 결과 확정 시 점주·결제 잠금 다음으로 환불 행을 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Refund r where r.id = :refundId and r.payment.id = :paymentId")
    Optional<Refund> findByIdAndPaymentIdForUpdate(
            @Param("refundId") Long refundId,
            @Param("paymentId") Long paymentId
    );

    Optional<Refund> findTopByPayment_IdAndStatusNotOrderByRequestedAtDescIdDesc(
            Long paymentId,
            RefundStatus status
    );

    boolean existsByPayment_IdAndStatus(Long paymentId, RefundStatus status);

    long countByPayment_Id(Long paymentId);
}
