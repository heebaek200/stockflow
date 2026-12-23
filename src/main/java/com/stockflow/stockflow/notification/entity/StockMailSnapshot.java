package com.stockflow.stockflow.notification.entity;

import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.notification.enums.NotificationType;
import java.util.Objects;

/** 재고 알림을 판정한 시점의 메일 표시값이다. */
public record StockMailSnapshot(String itemName, long quantity, long threshold, InventoryUnit baseUnit) {
    public StockMailSnapshot {
        Objects.requireNonNull(itemName, "itemName");
        Objects.requireNonNull(baseUnit, "baseUnit");
    }

    /** 잠금된 품목에서 이미 판정한 유형에 해당하는 기준값과 수량을 보존한다. */
    public static StockMailSnapshot capture(Item item, long quantity, NotificationType type) {
        Long threshold = switch (type) {
            case STOCK_SHORTAGE -> item.getShortageThreshold();
            case STOCK_EXCESS -> item.getOverstockThreshold();
            case ENTITLEMENT_EXPIRY -> throw new IllegalArgumentException("재고 알림 유형이 필요합니다.");
        };
        return new StockMailSnapshot(item.getName(), quantity, threshold, item.getBaseUnit());
    }
}
