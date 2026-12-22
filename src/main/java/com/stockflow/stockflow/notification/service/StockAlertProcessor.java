package com.stockflow.stockflow.notification.service;

import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.inventory.repository.StockBalanceRepository;
import com.stockflow.stockflow.inventory.service.StockAlertState;
import com.stockflow.stockflow.notification.enums.NotificationType;
import com.stockflow.stockflow.notification.entity.StockMailSnapshot;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.repository.StoreRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 예약 재고 알림 후보 한 건을 잠금 조회하고 최신 상태로 재판정한다. */
@Service
@RequiredArgsConstructor
public class StockAlertProcessor {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final StoreRepository storeRepository;
    private final ItemRepository itemRepository;
    private final StockBalanceRepository stockBalanceRepository;
    private final NotificationCreationService notifications;
    private final Clock clock;

    /** 점포·품목·현재고를 순서대로 잠근 뒤 아직 유효한 재고 경고만 생성한다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void processStockAlert(long ownerId, long storeId, long itemId) {
        Store store = storeRepository.findForStockAlertByIdAndOwnerId(storeId, ownerId).orElse(null);
        if (store == null) {
            return;
        }

        Item item = itemRepository.findLockedByStore_IdAndId(storeId, itemId).orElse(null);
        if (item == null || item.getDeletedAt() != null) {
            return;
        }

        StockBalance balance = stockBalanceRepository.findLockedByStore_IdAndItem_Id(storeId, itemId)
                .orElse(null);
        if (balance == null) {
            return;
        }

        Instant now = clock.instant();
        ZonedDateTime localNow = now.atZone(BUSINESS_ZONE);
        if (store.getStockAlertTime().isAfter(localNow.toLocalTime())) {
            return;
        }

        boolean headerVisible = Boolean.TRUE.equals(store.getStockHeaderEnabled());
        boolean emailEnabled = Boolean.TRUE.equals(store.getStockEmailEnabled());
        if (!headerVisible && !emailEnabled) {
            return;
        }

        StockAlertState state = StockAlertState.from(
                balance.getQuantity(), item.getShortageThreshold(), item.getOverstockThreshold());
        if (state == StockAlertState.NORMAL) {
            return;
        }

        NotificationType type = state.notificationType();
        LocalDateTime notifiedAt = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        notifications.createStockAlert(ownerId, storeId, itemId, type, localNow.toLocalDate(), notifiedAt,
                headerVisible, emailEnabled ? StockMailSnapshot.capture(item, balance.getQuantity(), type) : null);
    }
}
