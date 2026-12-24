package com.stockflow.stockflow.notification.entity;

import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.entity.OwnerIdentity;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.notification.enums.NotificationType;
import com.stockflow.stockflow.store.entity.Store;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 알림 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "notification", uniqueConstraints = {
        @UniqueConstraint(name = "uq_notification_owner_id", columnNames = {"owner_id", "event_key"})
})
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private OwnerIdentity owner;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "store_id")
    private Store store;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "item_id")
    private Item item;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "type_code", nullable = false, length = 32)
    private NotificationType typeCode;

    @Column(name = "event_key", nullable = false, length = 191)
    private String eventKey;

    @Column(name = "notified_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime notifiedAt;

    @Column(name = "header_visible", nullable = false)
    private Boolean headerVisible;

    @Column(name = "read_at", columnDefinition = "DATETIME(6)")
    private LocalDateTime readAt;

    /** 점주·점포·품목 참조와 이벤트 정보를 받아 새 알림을 만든다. */
    public static Notification create(Owner owner, Store store, Item item, NotificationType type,
                                      String eventKey, LocalDateTime notifiedAt, boolean headerVisible) {
        Notification notification = new Notification();
        notification.owner = Objects.requireNonNull(owner, "owner");
        notification.store = store;
        notification.item = item;
        notification.typeCode = Objects.requireNonNull(type, "type");
        notification.eventKey = Objects.requireNonNull(eventKey, "eventKey");
        notification.notifiedAt = Objects.requireNonNull(notifiedAt, "notifiedAt");
        notification.headerVisible = headerVisible;
        return notification;
    }
}
