package com.stockflow.stockflow.notification.entity;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.notification.enums.EmailDeliveryStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 이메일 발송 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "email_delivery")
public class EmailDelivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "notification_id", nullable = false)
    private Notification notification;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 32)
    private EmailDeliveryStatus status;

    @ColumnDefault("0")
    @Column(name = "attempt_count", nullable = false)
    private Integer attemptCount = 0;

    @Column(name = "last_attempt_at", columnDefinition = "DATETIME(6)")
    private LocalDateTime lastAttemptAt;

    @Column(name = "sent_at", columnDefinition = "DATETIME(6)")
    private LocalDateTime sentAt;

    @Column(name = "stock_item_name", length = 150)
    private String stockItemName;

    @Column(name = "stock_quantity")
    private Long stockQuantity;

    @Column(name = "stock_threshold")
    private Long stockThreshold;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "stock_base_unit", length = 32)
    private InventoryUnit stockBaseUnit;

    /** 알림의 최초 발송을 대기하는 행을 만든다. */
    public static EmailDelivery pending(Notification notification, StockMailSnapshot stock) {
        EmailDelivery delivery = new EmailDelivery();
        delivery.notification = Objects.requireNonNull(notification, "notification");
        delivery.status = EmailDeliveryStatus.PENDING;
        delivery.attemptCount = 0;
        if (stock != null) {
            delivery.stockItemName = stock.itemName();
            delivery.stockQuantity = stock.quantity();
            delivery.stockThreshold = stock.threshold();
            delivery.stockBaseUnit = stock.baseUnit();
        }
        return delivery;
    }

    /** 저장값이 있는 재고 메일만 원래 판정 시점의 값을 돌려준다. */
    public StockMailSnapshot stockSnapshot() {
        return stockItemName == null ? null
                : new StockMailSnapshot(stockItemName, stockQuantity, stockThreshold, stockBaseUnit);
    }
}
