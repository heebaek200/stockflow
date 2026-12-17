package com.stockflow.stockflow.notification.service;

import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.notification.entity.EmailDelivery;
import com.stockflow.stockflow.notification.entity.Notification;
import com.stockflow.stockflow.notification.enums.NotificationType;
import com.stockflow.stockflow.notification.event.NotificationEmailRequested;
import com.stockflow.stockflow.notification.repository.EmailDeliveryRepository;
import com.stockflow.stockflow.notification.repository.NotificationRepository;
import com.stockflow.stockflow.store.entity.Store;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
                                 boolean headerVisible, boolean emailEnabled) {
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
        if (emailEnabled) {
            queueEmailDelivery(notification);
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
        queueEmailDelivery(notification);
    }

    /** 로컬·CI에서 점주당 사전 일수별 테스트용 헤더 알림을 한 번씩 생성한다. */
    @Transactional
    public void createTestEntitlementExpiryAlerts(long ownerId, LocalDateTime notifiedAt) {
        Owner owner = entityManager.find(Owner.class, ownerId, LockModeType.PESSIMISTIC_WRITE);
        if (owner == null) {
            return;
        }

        for (int daysBefore : new int[]{7, 3, 1}) {
            String eventKey = "test:entitlement:expiry:days:" + daysBefore;
            if (notifications.findLockedByOwnerIdAndEventKey(ownerId, eventKey).isEmpty()) {
                notifications.save(Notification.create(owner, null, null, NotificationType.ENTITLEMENT_EXPIRY,
                        eventKey, notifiedAt, true));
            }
        }
    }

    /** 알림을 잠근 상태에서 발송 대기 행을 만들고 커밋 후 발송 이벤트를 게시한다. */
    private void queueEmailDelivery(Notification notification) {
        long notificationId = notification.getId();
        if (emailDeliveries.findLockedByNotificationId(notificationId).isEmpty()) {
            emailDeliveries.save(EmailDelivery.pending(notification));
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
