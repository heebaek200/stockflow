package com.stockflow.stockflow.billing.repository;

import com.stockflow.stockflow.billing.entity.Entitlement;
import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.JpaRepository;

/** 이용권의 기본 저장 및 조회를 제공한다. */
public interface EntitlementRepository extends JpaRepository<Entitlement, Long> {

    boolean existsByOwnerId(long ownerId);

    boolean existsByOwnerIdAndStartsAtLessThanEqualAndExpiresAtAfter(
            long ownerId, LocalDateTime startsAt, LocalDateTime expiresAt);
}
