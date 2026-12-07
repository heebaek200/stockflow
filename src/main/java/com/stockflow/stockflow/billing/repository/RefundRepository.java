package com.stockflow.stockflow.billing.repository;

import com.stockflow.stockflow.billing.entity.Refund;
import com.stockflow.stockflow.billing.enums.RefundStatus;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** 환불의 기본 저장 및 조회를 제공 */
public interface RefundRepository extends JpaRepository<Refund, Long> {

    Optional<Refund> findTopByPayment_IdAndStatusNotOrderByRequestedAtDescIdDesc(
            Long paymentId,
            RefundStatus status
    );

    boolean existsByPayment_IdAndStatus(Long paymentId, RefundStatus status);
}
