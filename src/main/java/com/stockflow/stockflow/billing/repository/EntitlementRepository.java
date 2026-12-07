
package com.stockflow.stockflow.billing.repository;

import com.stockflow.stockflow.billing.entity.Entitlement;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 이용권의 기본 저장 및 조회를 제공한다. */
public interface EntitlementRepository
        extends JpaRepository<Entitlement, Long> {

    // 점주의 이용권 전체 조회
    @Query("""
            SELECT e
            FROM Entitlement e
            WHERE e.owner.id = :ownerId
            ORDER BY e.expiresAt DESC
            """)
    List<Entitlement> findAllByOwnerId(
            @Param("ownerId") Long ownerId
    );

    // 현재 사용 가능한 이용권 조회
    @Query("""
            SELECT e
            FROM Entitlement e
            WHERE e.owner.id = :ownerId
              AND e.startsAt <= :now
              AND e.expiresAt > :now
            ORDER BY e.expiresAt DESC
            """)
    List<Entitlement> findActiveEntitlements(
            @Param("ownerId") Long ownerId,
            @Param("now") LocalDateTime now
    );

    // 특정 결제에 연결된 이용권 조회
    @Query("""
            SELECT e
            FROM Entitlement e
            WHERE e.payment.id = :paymentId
            """)
    Optional<Entitlement> findByPaymentId(
            @Param("paymentId") Long paymentId
    );

    // 이용권 연장 시 점주의 이용권 행 잠금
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
