package com.stockflow.stockflow.billing.repository;

import com.stockflow.stockflow.billing.entity.Entitlement;
import com.stockflow.stockflow.billing.dto.EntitlementExpiryCandidate;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Collection;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 이용권의 기본 저장 및 조회를 제공 */
public interface EntitlementRepository
        extends JpaRepository<Entitlement, Long> {

    /** 계정별로 아직 만료되지 않은 미환불 이용권 중 최종 만료 시각을 조회한다. */
    @Query("""
            select new com.stockflow.stockflow.billing.dto.EntitlementExpiryCandidate(
                e.owner.id, max(e.expiresAt))
            from Entitlement e
            where e.expiresAt > :now
              and not exists (
                  select r.id
                  from Refund r
                  where r.payment.id = e.payment.id
                    and r.status = com.stockflow.stockflow.billing.enums.RefundStatus.SUCCEEDED
              )
            group by e.owner.id
            """)
    List<EntitlementExpiryCandidate> findLatestFutureExpiresAtByOwner(
            @Param("now") LocalDateTime now
    );

    /** 점주의 이용권 전체 조회 */
    @Query("""
            select e
            from Entitlement e
            where e.owner.id = :ownerId
            order by e.expiresAt desc
            """)
    List<Entitlement> findAllByOwnerId(
            @Param("ownerId") Long ownerId
    );

    /** 아직 만료되지 않은 환불 제외 이용권 중 가장 늦은 만료 시각을 조회 */
    @Query("""
            select max(e.expiresAt)
            from Entitlement e
            where e.owner.id = :ownerId
              and e.expiresAt > :now
              and not exists (
                  select r.id
                  from Refund r
                  where r.payment.id = e.payment.id
                    and r.status = com.stockflow.stockflow.billing.enums.RefundStatus.SUCCEEDED
              )
            """)
    LocalDateTime findLatestUnexpiredExpiresAt(
            @Param("ownerId") Long ownerId,
            @Param("now") LocalDateTime now
    );

    /** 결제 한 건으로 이미 이용권을 만들었는지 확인 */
    boolean existsByPaymentId(Long paymentId);

    /** 점주가 과거에 이용권을 받은 적이 있는지 확인 */
    boolean existsByOwnerId(Long ownerId);

    /** 전액 환불되지 않은 이용권 중 시작 시각이 가장 늦은 건을 조회 */
    @Query("""
            select e
            from Entitlement e
            where e.owner.id = :ownerId
              and not exists (
                  select r.id
                  from Refund r
                  where r.payment.id = e.payment.id
                    and r.status = com.stockflow.stockflow.billing.enums.RefundStatus.SUCCEEDED
              )
            order by e.startsAt desc, e.id desc
            """)
    List<Entitlement> findLatestUnrefundedByOwnerId(
            @Param("ownerId") Long ownerId,
            Pageable pageable
    );

    /** 특정 결제에 연결된 이용권 조회 */
    @Query("""
            select e
            from Entitlement e
            where e.payment.id = :paymentId
            """)
    Optional<Entitlement> findByPaymentId(
            @Param("paymentId") Long paymentId
    );

    /** 결제 목록에 포함된 결제들의 이용권을 한 번에 조회 */
    List<Entitlement> findAllByPayment_IdIn(Collection<Long> paymentIds);

    /** 이용권 연장 시 점주의 이용권 행을 잠금 조회 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select e
            from Entitlement e
            where e.owner.id = :ownerId
            order by e.expiresAt desc
            """)
    List<Entitlement> findAllByOwnerIdForUpdate(
            @Param("ownerId") Long ownerId
    );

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
