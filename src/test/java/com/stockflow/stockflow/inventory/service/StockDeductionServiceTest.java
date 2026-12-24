package com.stockflow.stockflow.inventory.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.inventory.entity.StockDeductionAttempt.Key;
import com.stockflow.stockflow.inventory.repository.StockDeductionAttemptRepository;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.inventory.dto.StockDeductionRequest;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.inventory.entity.StockMovement;
import com.stockflow.stockflow.inventory.enums.MovementType;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.inventory.repository.StockDeductionAttemptRepository;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tools.jackson.databind.json.JsonMapper;

class StockDeductionServiceTest {
    private static final Instant BEFORE_KST_MIDNIGHT = Instant.parse("2026-12-08T14:59:59Z");
    private static final Instant AFTER_KST_MIDNIGHT = Instant.parse("2026-12-08T15:00:01Z");

    /** 품목 잠금을 기다리며 한국 업무일이 바뀌면 잠금 이후 시각을 기록한다. */
    @ParameterizedTest
    @EnumSource(value = MovementType.class, names = {"SALE", "CONSUMPTION_ISSUE", "OTHER_ISSUE"})
    void usesTimeAfterItemLockEvenWhenTheWaitCrossesKoreanMidnight(MovementType type) {
        AccountPrincipal principal = new AccountPrincipal(1L, AccountRole.OWNER, "session");
        ItemRepository items = mock(ItemRepository.class);
        Item item = mock(Item.class);
        Clock clock = mock(Clock.class);
        StockChangeService changes = mock(StockChangeService.class);
        StockBalance balance = mock(StockBalance.class);
        StockMovement movement = mock(StockMovement.class);
        AtomicReference<Instant> time = new AtomicReference<>(BEFORE_KST_MIDNIGHT);

        when(clock.instant()).thenAnswer(invocation -> time.get());
        when(items.findLockedByStore_IdAndId(2L, 3L)).thenAnswer(invocation -> {
            // 잠금 조회가 돌아올 때는 자정이 지난 상태를 재현한다.
            time.set(AFTER_KST_MIDNIGHT);
            return Optional.of(item);
        });
        when(item.getId()).thenReturn(3L);
        when(balance.getItem()).thenReturn(item);
        when(balance.getQuantity()).thenReturn(4L);
        when(balance.getVersion()).thenReturn(2L);
        when(movement.getId()).thenReturn(5L);
        when(movement.getStockBalance()).thenReturn(balance);
        when(changes.apply(eq(principal), eq(2L), eq(3L), eq(type), eq(-1L), any(), any()))
                .thenReturn(movement);

        StockDeductionService service = new StockDeductionService(mock(StoreAuthorization.class), items,
                mock(StockMovementRepository.class), changes, mock(EntityManager.class), clock,
                mock(StockDeductionAttemptRepository.class), new StockAttemptService(JsonMapper.builder().build()));
        if (type == MovementType.SALE) {
            service.createSale(principal, 2L, null, new StockDeductionRequest.Sale(3L, 1L, 0L));
        } else {
            service.createIssue(principal, 2L, null,
                    new StockDeductionRequest.Issue(3L, 1L, type == MovementType.OTHER_ISSUE));
        }

        verify(changes).apply(eq(principal), eq(2L), eq(3L), eq(type), eq(-1L),
                eq(AFTER_KST_MIDNIGHT), any());
    }
}
