package com.stockflow.stockflow.notification.repository;

import com.stockflow.stockflow.notification.entity.Notification;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 점주별 헤더 알림의 조회와 읽음 상태 변경을 처리한다. */
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    @Query(value = """
            SELECT n.*
            FROM notification n
            WHERE n.owner_id = :ownerId AND n.header_visible = TRUE
            ORDER BY n.notified_at DESC, n.id DESC
            LIMIT :size OFFSET :offset
            """, nativeQuery = true)
    List<Notification> findHeaderPage(@Param("ownerId") long ownerId,
                                      @Param("size") long size, @Param("offset") long offset);

    long countByOwner_IdAndHeaderVisibleTrue(long ownerId);

    long countByOwner_IdAndHeaderVisibleTrueAndReadAtIsNull(long ownerId);

    boolean existsByIdAndOwner_IdAndHeaderVisibleTrue(long notificationId, long ownerId);

    @Modifying
    @Query("""
            UPDATE Notification n
            SET n.readAt = :readAt
            WHERE n.id = :notificationId AND n.owner.id = :ownerId
              AND n.headerVisible = true AND n.readAt IS NULL
            """)
    int markHeaderRead(@Param("ownerId") long ownerId,
                       @Param("notificationId") long notificationId, @Param("readAt") LocalDateTime readAt);

    @Modifying
    @Query("""
        UPDATE Notification n
        SET n.readAt = :readAt
        WHERE n.owner.id = :ownerId
          AND n.headerVisible = true
          AND n.readAt IS NULL
        """)
    void markAllUnreadHeaderAsRead(@Param("ownerId") long ownerId,
                                   @Param("readAt") LocalDateTime readAt);
}