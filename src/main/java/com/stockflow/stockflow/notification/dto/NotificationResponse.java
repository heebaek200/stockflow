package com.stockflow.stockflow.notification.dto;

import com.stockflow.stockflow.notification.enums.NotificationType;
import java.time.OffsetDateTime;
import java.util.List;

/** 헤더 알림 API가 공개하는 응답 타입이다. */
public final class NotificationResponse {

    private NotificationResponse() {
    }

    public record Item(long id, NotificationType type, Long storeId, Long itemId,
                       OffsetDateTime notifiedAt, OffsetDateTime readAt) {
    }

    public record Page(List<Item> items, long page, long size, long totalElements, long unreadCount) {
    }

    public record Read(long unreadCount) {
    }
}