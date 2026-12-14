package com.stockflow.stockflow.notification.repository;

import com.stockflow.stockflow.notification.entity.EmailDelivery;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 이메일 발송의 기본 저장 및 조회를 제공한다. */
public interface EmailDeliveryRepository extends JpaRepository<EmailDelivery, Long> {

    /** 알림마다 PENDING 발송 행을 멱등하게 추가한다. */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO email_delivery (notification_id, status, attempt_count)
            VALUES (:notificationId, 'PENDING', 0)
            ON DUPLICATE KEY UPDATE id = LAST_INSERT_ID(id)
            """, nativeQuery = true)
    void insertIfAbsent(@Param("notificationId") long notificationId);

    /** 여러 서버 중 한 곳만 최초 발송 시도를 소유하도록 PENDING 행을 원자적으로 선점한다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            UPDATE email_delivery
            SET attempt_count = attempt_count + 1, last_attempt_at = :attemptedAt
            WHERE notification_id = :notificationId
              AND status = 'PENDING'
              AND attempt_count = 0
            """, nativeQuery = true)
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
}
