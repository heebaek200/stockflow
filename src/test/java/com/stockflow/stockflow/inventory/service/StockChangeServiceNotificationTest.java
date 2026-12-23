package com.stockflow.stockflow.inventory.service;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.inventory.entity.StockMovement;
import com.stockflow.stockflow.inventory.enums.MovementType;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.inventory.repository.StockBalanceRepository;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository;
import com.stockflow.stockflow.inventory.repository.StocktakeRepository;
import com.stockflow.stockflow.notification.enums.NotificationType;
import com.stockflow.stockflow.notification.entity.StockMailSnapshot;
import com.stockflow.stockflow.notification.service.NotificationCreationService;
import com.stockflow.stockflow.store.entity.Store;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class StockChangeServiceNotificationTest {
    private static final Instant NOW = Instant.parse("2026-12-14T01:00:00Z");
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    /** 재고가 임계값 아래로 처음 내려가면 한국 업무일 키로 부족 알림 생성을 요청한다. */
    @Test
    void createsShortageAlertOnTransitionIntoShortage() {
        ChangeFixture fixture = new ChangeFixture(11L, 9L);

        fixture.service.apply(fixture.principal, 2L, 3L, MovementType.RECEIPT,
                -2L, NOW, StockMovement.Source.none());

        verify(fixture.alerts).createStockAlert(1L, 2L, 3L, NotificationType.STOCK_SHORTAGE,
                LocalDate.of(2026, 12, 14), LocalDateTime.ofInstant(NOW, ZoneOffset.UTC), true, new StockMailSnapshot("종이컵", 9L, 10L, InventoryUnit.EA));
    }

    /** 재고가 과잉 기준을 넘으면 과잉 알림을 생성한다. */
    @Test
    void createsExcessAlertOnTransitionIntoExcess() {
        ChangeFixture fixture = new ChangeFixture(29L, 31L);

        fixture.service.apply(fixture.principal, 2L, 3L, MovementType.RECEIPT,
                2L, NOW, StockMovement.Source.none());

        verify(fixture.alerts).createStockAlert(1L, 2L, 3L, NotificationType.STOCK_EXCESS,
                LocalDate.of(2026, 12, 14), LocalDateTime.ofInstant(NOW, ZoneOffset.UTC), true, new StockMailSnapshot("종이컵", 31L, 30L, InventoryUnit.EA));
    }

    /** 이미 부족한 상태로 유지되는 재고 변경은 즉시 재알림하지 않는다. */
    @Test
    void doesNotCreateAnotherImmediateAlertWhileShortageContinues() {
        ChangeFixture fixture = new ChangeFixture(9L, 8L);

        fixture.service.apply(fixture.principal, 2L, 3L, MovementType.RECEIPT,
                -1L, NOW, StockMovement.Source.none());

        verify(fixture.alerts, never()).createStockAlert(
                eq(1L), eq(2L), eq(3L), eq(NotificationType.STOCK_SHORTAGE),
                eq(LocalDate.of(2026, 12, 14)), eq(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC)), eq(true), any());
    }

    /** 헤더를 끄고 이메일만 켠 경우 헤더 비표시 알림 행은 유지한다. */
    @Test
    void keepsEmailOnlyAlertHiddenFromHeader() {
        ChangeFixture fixture = new ChangeFixture(11L, 9L, false, true);

        fixture.service.apply(fixture.principal, 2L, 3L, MovementType.RECEIPT,
                -2L, NOW, StockMovement.Source.none());

        verify(fixture.alerts).createStockAlert(1L, 2L, 3L, NotificationType.STOCK_SHORTAGE,
                LocalDate.of(2026, 12, 14), LocalDateTime.ofInstant(NOW, ZoneOffset.UTC), false, new StockMailSnapshot("종이컵", 9L, 10L, InventoryUnit.EA));
    }

    /** 헤더와 이메일을 모두 끈 경우에는 전달할 채널이 없어 알림 행을 만들지 않는다. */
    @Test
    void skipsAlertWhenBothChannelsAreDisabled() {
        ChangeFixture fixture = new ChangeFixture(11L, 9L, false, false);

        fixture.service.apply(fixture.principal, 2L, 3L, MovementType.RECEIPT,
                -2L, NOW, StockMovement.Source.none());

        verify(fixture.alerts, never()).createStockAlert(
                eq(1L), eq(2L), eq(3L), eq(NotificationType.STOCK_SHORTAGE),
                eq(LocalDate.of(2026, 12, 14)), eq(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC)), eq(false), any());
    }

    private static final class ChangeFixture {
        private final AccountPrincipal principal = new AccountPrincipal(1L, AccountRole.OWNER, "session");
        private final NotificationCreationService alerts = mock(NotificationCreationService.class);
        private final StockChangeService service;

        private ChangeFixture(long before, long after) {
            this(before, after, true, true);
        }

        private ChangeFixture(long before, long after, boolean headerEnabled, boolean emailEnabled) {
            ItemRepository items = mock(ItemRepository.class);
            StockBalanceRepository balances = mock(StockBalanceRepository.class);
            StockMovementRepository movements = mock(StockMovementRepository.class);
            StocktakeRepository stocktakes = mock(StocktakeRepository.class);
            EntityManager entityManager = mock(EntityManager.class);
            Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
            Item item = mock(Item.class);
            Store store = mock(Store.class);
            Owner owner = mock(Owner.class);
            StockBalance balance = mock(StockBalance.class);

            when(items.findLockedDeletionFlag(2L, 3L)).thenReturn(Optional.of(0));
            when(balances.findByStore_IdAndItem_Id(2L, 3L)).thenReturn(Optional.of(balance));
            when(balances.advanceVersion(5L, 0L, after, LocalDateTime.ofInstant(NOW, ZoneOffset.UTC)))
                    .thenReturn(1);
            when(entityManager.getReference(Owner.class, 1L)).thenReturn(owner);
            when(item.getId()).thenReturn(3L);
            org.mockito.Mockito.lenient().when(item.getName()).thenReturn("종이컵");
            org.mockito.Mockito.lenient().when(item.getBaseUnit()).thenReturn(InventoryUnit.EA);
            when(item.getShortageThreshold()).thenReturn(10L);
            when(item.getOverstockThreshold()).thenReturn(30L);
            when(store.getId()).thenReturn(2L);
            when(store.getOwner()).thenReturn(owner);
            when(store.getStockHeaderEnabled()).thenReturn(headerEnabled);
            when(store.getStockEmailEnabled()).thenReturn(emailEnabled);
            when(owner.getId()).thenReturn(1L);
            when(balance.getId()).thenReturn(5L);
            when(balance.getQuantity()).thenReturn(before, after);
            when(balance.getVersion()).thenReturn(0L, 1L);
            when(balance.getItem()).thenReturn(item);
            when(balance.getStore()).thenReturn(store);
            when(movements.save(org.mockito.ArgumentMatchers.any(StockMovement.class)))
                    .thenAnswer(invocation -> invocation.getArgument(0));

            service = new StockChangeService(items, balances, movements, stocktakes,
                    alerts, entityManager, clock);
        }
    }
}
