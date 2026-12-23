package com.stockflow.stockflow.notification.service;

import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.notification.entity.EmailDelivery;
import com.stockflow.stockflow.notification.entity.Notification;
import com.stockflow.stockflow.notification.entity.StockMailSnapshot;
import com.stockflow.stockflow.notification.enums.NotificationType;
import com.stockflow.stockflow.notification.event.NotificationEmailRequested;
import com.stockflow.stockflow.notification.repository.EmailDeliveryRepository;
import com.stockflow.stockflow.notification.repository.NotificationRepository;
import com.stockflow.stockflow.store.entity.Store;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/** 재고와 이용권 알림 이벤트를 중복 없이 저장한다. */
@RequiredArgsConstructor
@Service
public class NotificationCreationService {

    private static final DateTimeFormatter ENTITLEMENT_EXPIRY_KEY_TIME =
            DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmssSSSSSS");

    private final NotificationRepository notifications;
    private final EmailDeliveryRepository emailDeliveries;
    private final ApplicationEventPublisher events;
    private final EntityManager entityManager;

    /** 한국 업무일 기준 재고 부족·과잉 알림을 한 번만 생성한다. 호출자는 품목과 현재고를 먼저 잠근다. */
    @Transactional
    public void createStockAlert(long ownerId, long storeId, long itemId, NotificationType type,
                                 LocalDate businessDate, LocalDateTime notifiedAt,
                                 boolean headerVisible, StockMailSnapshot stockMail) {
        if (ownerId <= 0 || storeId <= 0 || itemId <= 0) {
            throw new IllegalArgumentException("알림 소유자, 점포, 품목 ID는 양수여야 합니다.");
        }
        if (type != NotificationType.STOCK_SHORTAGE && type != NotificationType.STOCK_EXCESS) {
            throw new IllegalArgumentException("재고 알림 타입은 부족 또는 과잉이어야 합니다.");
        }
        Objects.requireNonNull(businessDate, "businessDate");
        Objects.requireNonNull(notifiedAt, "notifiedAt");

        String eventKey = "stock:" + storeId + ":item:" + itemId + ":" + type.name() + ":" + businessDate;
        if (notifications.findLockedByOwnerIdAndEventKey(ownerId, eventKey).isPresent()) {
            return;
        }

        Notification notification = notifications.save(createNotification(ownerId, storeId, itemId,
                type, eventKey, notifiedAt, headerVisible));
        if (stockMail != null) {
            queueEmailDelivery(notification, stockMail);
        }
    }

    /** 최종 만료 시각과 사전 일수 조합으로 이용권 만료 알림을 한 번만 생성한다. 호출자는 점주를 먼저 잠근다. */
    @Transactional
    public void createEntitlementExpiryAlert(long ownerId, LocalDateTime finalExpiresAt, int daysBefore,
                                             LocalDateTime notifiedAt, boolean headerVisible) {
        if (ownerId <= 0) {
            throw new IllegalArgumentException("알림 소유자 ID는 양수여야 합니다.");
        }
        if (daysBefore != 1 && daysBefore != 3 && daysBefore != 7) {
            throw new IllegalArgumentException("이용권 만료 알림은 7일, 3일, 1일 전만 지원합니다.");
        }
        Objects.requireNonNull(finalExpiresAt, "finalExpiresAt");
        Objects.requireNonNull(notifiedAt, "notifiedAt");

        LocalDateTime expiryAtDatabasePrecision = finalExpiresAt.truncatedTo(ChronoUnit.MICROS);
        String eventKey = "entitlement:expires:"
                + expiryAtDatabasePrecision.format(ENTITLEMENT_EXPIRY_KEY_TIME)
                + ":days:" + daysBefore;
        Notification notification = notifications.findLockedByOwnerIdAndEventKey(ownerId, eventKey)
                .orElseGet(() -> notifications.save(createNotification(ownerId, null, null,
                        NotificationType.ENTITLEMENT_EXPIRY, eventKey, notifiedAt, headerVisible)));
        queueEmailDelivery(notification, null);
    }

    /** 알림을 잠근 상태에서 발송 대기 행을 만들고 커밋 후 발송 이벤트를 게시한다. */
    private void queueEmailDelivery(Notification notification, StockMailSnapshot stockMail) {
        long notificationId = notification.getId();
        if (emailDeliveries.findLockedByNotificationId(notificationId).isEmpty()) {
            emailDeliveries.save(EmailDelivery.pending(notification, stockMail));
        }
        events.publishEvent(new NotificationEmailRequested(notificationId));
    }

    /** 잠금된 업무 행의 참조만 사용해 알림 엔티티를 구성한다. */
    private Notification createNotification(long ownerId, Long storeId, Long itemId, NotificationType type,
                                            String eventKey, LocalDateTime notifiedAt, boolean headerVisible) {
        Owner owner = entityManager.getReference(Owner.class, ownerId);
        Store store = storeId == null ? null : entityManager.getReference(Store.class, storeId);
        Item item = itemId == null ? null : entityManager.getReference(Item.class, itemId);
        return Notification.create(owner, store, item, type, eventKey, notifiedAt, headerVisible);
    }
}
