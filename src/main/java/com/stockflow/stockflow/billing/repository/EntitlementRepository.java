package com.stockflow.stockflow.billing.repository;

import com.stockflow.stockflow.billing.entity.Entitlement;
import java.time.LocalDateTime;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 이용권의 기본 저장 및 조회를 제공한다. */
public interface EntitlementRepository extends JpaRepository<Entitlement, Long> {

    boolean existsByOwnerId(long ownerId);

    @Query("""
        select case when count(e) > 0 then true else false end
        from Entitlement e
        where e.owner.id = :ownerId
          and e.startsAt <= :now
          and e.expiresAt > :now
          and not exists (
              select r.id
              from Refund r
              where r.payment.id = e.payment.id
                and r.status =
                    com.stockflow.stockflow.billing.enums.RefundStatus.SUCCEEDED
          )
        """)
    boolean existsActiveUnrefundedByOwnerId(
            @Param("ownerId") long ownerId,
            @Param("now") LocalDateTime now);
}
