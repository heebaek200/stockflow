
package com.stockflow.stockflow.billing.repository;

import com.stockflow.stockflow.billing.entity.Entitlement;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 이용권의 기본 저장 및 조회를 제공 */
public interface EntitlementRepository
        extends JpaRepository<Entitlement, Long> {

    /** 점주의 이용권 전체 조회 */
    @Query("""
            SELECT e
            FROM Entitlement e
            WHERE e.owner.id = :ownerId
            ORDER BY e.expiresAt DESC
            """)
    List<Entitlement> findAllByOwnerId(
            @Param("ownerId") Long ownerId
    );

    /** 현재 사용 가능하고 환불 완료되지 않은 이용권 조회 */
    @Query("""
            SELECT e
            FROM Entitlement e
            WHERE e.owner.id = :ownerId
              AND e.startsAt <= :now
              AND e.expiresAt > :now
              AND NOT EXISTS (
                  SELECT r.id
                  FROM Refund r
                  WHERE r.payment.id = e.payment.id
                    AND r.status = com.stockflow.stockflow.billing.enums.RefundStatus.SUCCEEDED
              )
            ORDER BY e.expiresAt DESC
            """)
    List<Entitlement> findActiveEntitlements(
            @Param("ownerId") Long ownerId,
            @Param("now") LocalDateTime now
    );

    /** 아직 만료되지 않은 환불 제외 이용권 중 가장 늦은 만료 시각을 조회 */
    @Query("""
            SELECT MAX(e.expiresAt)
            FROM Entitlement e
            WHERE e.owner.id = :ownerId
              AND e.expiresAt > :now
              AND NOT EXISTS (
                  SELECT r.id
                  FROM Refund r
                  WHERE r.payment.id = e.payment.id
                    AND r.status = com.stockflow.stockflow.billing.enums.RefundStatus.SUCCEEDED
              )
            """)
    LocalDateTime findLatestUnexpiredExpiresAt(
            @Param("ownerId") Long ownerId,
            @Param("now") LocalDateTime now
    );

    /** 결제 한 건으로 이미 이용권을 만들었는지 확인 */
    boolean existsByPayment_Id(Long paymentId);

    /** 점주가 과거에 이용권을 받은 적이 있는지 확인 */
    boolean existsByOwner_Id(Long ownerId);

    /** 전액 환불되지 않은 이용권 중 시작 시각이 가장 늦은 건을 조회 */
    @Query("""
            SELECT e
            FROM Entitlement e
            WHERE e.owner.id = :ownerId
              AND NOT EXISTS (
                  SELECT r.id
                  FROM Refund r
                  WHERE r.payment.id = e.payment.id
                    AND r.status = com.stockflow.stockflow.billing.enums.RefundStatus.SUCCEEDED
              )
            ORDER BY e.startsAt DESC, e.id DESC
            """)
    List<Entitlement> findLatestUnrefundedByOwnerId(
            @Param("ownerId") Long ownerId,
            Pageable pageable
    );

    /** 특정 결제에 연결된 이용권 조회 */
    @Query("""
            SELECT e
            FROM Entitlement e
            WHERE e.payment.id = :paymentId
            """)
    Optional<Entitlement> findByPaymentId(
            @Param("paymentId") Long paymentId
    );

    /** 이용권 연장 시 점주의 이용권 행을 잠금 조회 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT e
            FROM Entitlement e
            WHERE e.owner.id = :ownerId
            ORDER BY e.expiresAt DESC
            """)
    List<Entitlement> findAllByOwnerIdForUpdate(
            @Param("ownerId") Long ownerId
    );
}
