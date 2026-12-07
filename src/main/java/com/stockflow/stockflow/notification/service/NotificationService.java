package com.stockflow.stockflow.notification.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.notification.dto.NotificationPageRequest;
import com.stockflow.stockflow.notification.dto.NotificationResponse;
import com.stockflow.stockflow.notification.entity.Notification;
import com.stockflow.stockflow.notification.repository.NotificationRepository;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 현재 점주의 알림을 조회하고 읽음 상태를 관리한다. */
@Service
public class NotificationService {

    private final NotificationRepository notifications;
    private final Clock clock;

    public NotificationService(NotificationRepository notifications, Clock clock) {
        this.notifications = notifications;
        this.clock = clock;
    }

    /** 전체 건수와 미열람 건수를 포함한 헤더 알림 페이지를 조회한다. */
    @Transactional(readOnly = true)
    public NotificationResponse.Page list(AccountPrincipal principal, NotificationPageRequest request) {
        long ownerId = requireOwner(principal);
        // 목록은 현재 페이지 분량만 가져오고, 전체 건수와 미열람 건수는 페이지와 별도로 센다.
        long total = notifications.countByOwner_IdAndHeaderVisibleTrue(ownerId);
        long unread = unreadCount(ownerId);
        long page = request.page();
        long size = request.size();

        // 빈 페이지를 먼저 판단해 page * size의 오버플로를 피한다.
        if (total == 0 || page > (total - 1) / size) {
            return new NotificationResponse.Page(List.of(), page, size, total, unread);
        }

        List<NotificationResponse.Item> items = notifications.findHeaderPage(ownerId, size, page * size)
                .stream()
                .map(NotificationService::toItem)
                .toList();
        return new NotificationResponse.Page(items, page, size, total, unread);
    }

    /** 자기 헤더 알림 하나를 읽음 처리하고 남은 건수를 반환한다. */
    @Transactional
    public NotificationResponse.Read read(AccountPrincipal principal, long notificationId) {
        long ownerId = requireOwner(principal);
        int changed = notifications.markHeaderRead(ownerId, notificationId, nowUtc());
        // 변경이 없으면 이미 읽은 자기 헤더 알림인지 확인하고, 조회 범위 밖이면 404를 반환한다.
        if (changed == 0 && !notifications.existsByIdAndOwner_IdAndHeaderVisibleTrue(
                notificationId, ownerId)) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }
        return new NotificationResponse.Read(unreadCount(ownerId));
    }

    /** 페이지에 관계없이 현재 점주의 모든 미열람 헤더 알림을 읽음 처리한다. */
    @Transactional
    public NotificationResponse.Read readAll(AccountPrincipal principal) {
        long ownerId = requireOwner(principal);
        // 현재 점주의 헤더 알림 중 아직 읽지 않은 행만 한 번에 갱신한다.
        notifications.markAllUnreadHeaderAsRead(ownerId, nowUtc());
        return new NotificationResponse.Read(unreadCount(ownerId));
    }

    /** 점주 권한을 확인하고, 알림 조회와 읽음 처리에 사용할 본인 계정 ID를 반환한다. */
    private static long requireOwner(AccountPrincipal principal) {
        if (principal.role() != AccountRole.OWNER) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        return principal.accountId();
    }

    /** 현재 점주의 헤더 알림 중 아직 읽지 않은 건을 페이지와 관계없이 센다. */
    private long unreadCount(long ownerId) {
        return notifications.countByOwner_IdAndHeaderVisibleTrueAndReadAtIsNull(ownerId);
    }

    /** DB의 읽음 시각에 저장할 현재 UTC 시각을 구한다. */
    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    /** 알림 엔티티에서 API에 공개할 필드만 골라 응답 항목으로 변환한다. */
    private static NotificationResponse.Item toItem(Notification notification) {
        LocalDateTime readAt = notification.getReadAt();

        // DB에 UTC로 저장된 시각에 UTC 오프셋을 붙인다. 미열람 상태는 null로 반환한다.
        return new NotificationResponse.Item(
                notification.getId(),
                notification.getTypeCode(),
                notification.getStore() == null ? null : notification.getStore().getId(),
                notification.getItem() == null ? null : notification.getItem().getId(),
                notification.getNotifiedAt().atOffset(ZoneOffset.UTC),
                readAt == null ? null : readAt.atOffset(ZoneOffset.UTC));
    }
}