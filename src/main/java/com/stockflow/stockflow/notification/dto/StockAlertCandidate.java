package com.stockflow.stockflow.notification.dto;

import com.stockflow.stockflow.notification.enums.NotificationType;

/** 현재 재고 상태와 점포 예약 시각에 따라 보낼 재고 알림 대상이다. */
public record StockAlertCandidate(long ownerId, long storeId, long itemId,
                                  NotificationType type, boolean headerVisible, boolean emailEnabled) {
}
