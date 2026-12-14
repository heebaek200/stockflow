package com.stockflow.stockflow.notification.service;

import com.stockflow.stockflow.notification.enums.NotificationType;
import com.stockflow.stockflow.notification.event.NotificationEmailRequested;
import com.stockflow.stockflow.notification.repository.EmailDeliveryRepository;
import com.stockflow.stockflow.notification.repository.NotificationRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.format.DateTimeFormatter;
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

    /** 한국 업무일 기준 재고 부족·과잉 알림을 한 번만 생성한다. */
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
        notifications.insertIfAbsent(ownerId, storeId, itemId, type.name(), eventKey, notifiedAt, headerVisible);
        if (emailEnabled) {
            queueEmailDelivery(ownerId, eventKey);
        }
    }

    /** 최종 만료 시각과 사전 일수 조합으로 이용권 만료 알림을 한 번만 생성한다. */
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
        notifications.insertIfAbsent(ownerId, null, null, NotificationType.ENTITLEMENT_EXPIRY.name(),
                eventKey, notifiedAt, headerVisible);
        queueEmailDelivery(ownerId, eventKey);
    }

    /** 이메일 전송 행을 알림과 원자적으로 만들고 커밋 후 발송 이벤트를 게시한다. */
    private void queueEmailDelivery(long ownerId, String eventKey) {
        long notificationId = notifications.findIdByOwnerIdAndEventKey(ownerId, eventKey)
                .orElseThrow(() -> new IllegalStateException("저장된 알림을 찾을 수 없습니다."));
        emailDeliveries.insertIfAbsent(notificationId);
        events.publishEvent(new NotificationEmailRequested(notificationId));
    }
}
