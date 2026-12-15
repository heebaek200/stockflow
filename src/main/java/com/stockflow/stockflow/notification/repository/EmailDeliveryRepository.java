package com.stockflow.stockflow.notification.repository;

import com.stockflow.stockflow.notification.entity.EmailDelivery;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 이메일 발송의 기본 저장 및 조회를 제공한다. */
public interface EmailDeliveryRepository extends JpaRepository<EmailDelivery, Long> {

    /** 잠근 알림에 연결된 이메일 발송 기록이 있는지 조회한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM EmailDelivery d WHERE d.notification.id = :notificationId")
    Optional<EmailDelivery> findLockedByNotificationId(@Param("notificationId") long notificationId);

    /** 발송 대기 중이고 아직 시도하지 않은 한 건만 원자적으로 선점한다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE EmailDelivery d
               SET d.attemptCount = d.attemptCount + 1,
                   d.lastAttemptAt = :attemptedAt
             WHERE d.notification.id = :notificationId
               AND d.status = com.stockflow.stockflow.notification.enums.EmailDeliveryStatus.PENDING
               AND d.attemptCount = 0
            """)
    int claimInitialAttempt(@Param("notificationId") long notificationId,
                            @Param("attemptedAt") LocalDateTime attemptedAt);

    /** 발송에 필요한 알림·점주·점포 정보를 한 번에 읽는다. */
    @Query("""
            SELECT d
            FROM EmailDelivery d
            JOIN FETCH d.notification n
            JOIN FETCH n.owner
            LEFT JOIN FETCH n.store
            WHERE n.id = :notificationId
            """)
    Optional<EmailDelivery> findForSendingByNotificationId(@Param("notificationId") long notificationId);

    /** SMTP 접수가 성공한 발송 행을 완료 처리한다. */
    @Modifying
    @Query("""
            UPDATE EmailDelivery d
            SET d.status = com.stockflow.stockflow.notification.enums.EmailDeliveryStatus.SENT,
                d.sentAt = :sentAt
            WHERE d.notification.id = :notificationId
            """)
    int markSent(@Param("notificationId") long notificationId, @Param("sentAt") LocalDateTime sentAt);

    /** SMTP 발송 실패를 동일 발송 행에 기록한다. */
    @Modifying
    @Query("""
            UPDATE EmailDelivery d
            SET d.status = com.stockflow.stockflow.notification.enums.EmailDeliveryStatus.FAILED
            WHERE d.notification.id = :notificationId
              AND d.status = com.stockflow.stockflow.notification.enums.EmailDeliveryStatus.PENDING
            """)
    int markFailed(@Param("notificationId") long notificationId);

    @Query("""
       SELECT d.notification.id FROM EmailDelivery d
       WHERE d.status = com.stockflow.stockflow.notification.enums.EmailDeliveryStatus.PENDING
         AND d.attemptCount = 0
       ORDER BY d.notification.id
       """)
    List<Long> findUnattemptedNotificationIds(Pageable pageable);
}
