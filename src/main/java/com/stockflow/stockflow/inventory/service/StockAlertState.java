package com.stockflow.stockflow.inventory.service;

import com.stockflow.stockflow.notification.enums.NotificationType;

/** 수량과 품목별 경고 기준으로 계산한 현재 재고 경고 상태다. */
public enum StockAlertState {
    NORMAL,
    SHORTAGE,
    EXCESS;

    public static StockAlertState from(long quantity, Long shortageThreshold, Long overstockThreshold) {
        if (shortageThreshold != null && quantity < shortageThreshold) {
            return SHORTAGE;
        }
        if (overstockThreshold != null && quantity > overstockThreshold) {
            return EXCESS;
        }
        return NORMAL;
    }

    public NotificationType notificationType() {
        return switch (this) {
            case SHORTAGE -> NotificationType.STOCK_SHORTAGE;
            case EXCESS -> NotificationType.STOCK_EXCESS;
            case NORMAL -> throw new IllegalStateException("정상 재고에는 알림 타입이 없습니다.");
        };
    }
}
