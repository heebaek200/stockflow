package com.stockflow.stockflow.recommendation;


import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.stockflow.stockflow.recommendation.dto.TurnoverResponse;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.inventory.enums.ItemKind;
import com.stockflow.stockflow.inventory.repository.*;
import com.stockflow.stockflow.recommendation.entity.TurnoverSetting;
import com.stockflow.stockflow.recommendation.enums.TurnoverTemplate;
import com.stockflow.stockflow.recommendation.repository.TurnoverSettingRepository;
import com.stockflow.stockflow.recommendation.service.TurnoverService;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 서비스의 사유 우선순위와 응답 반올림 전 판정을 검증한다. */
class TurnoverUnavailableTest {
    final ItemRepository items = mock(ItemRepository.class);
    final StockBalanceRepository balances = mock(StockBalanceRepository.class);
    final StockMovementRepository movements = mock(StockMovementRepository.class);
    final TurnoverSettingRepository settings = mock(TurnoverSettingRepository.class);
    final Item item = mock(Item.class);
    final StockBalance balance = mock(StockBalance.class);
    final TurnoverService service = new TurnoverService(mock(StoreAuthorization.class), items, balances,
            movements, settings, Clock.fixed(Instant.parse("2026-12-14T00:00:00Z"), ZoneOffset.UTC));

    @BeforeEach void setup() {
        when(items.findByStore_IdAndIdAndDeletedAtIsNull(1, 2)).thenReturn(Optional.of(item));
        when(balances.findByStore_IdAndItem_Id(1, 2)).thenReturn(Optional.of(balance));
        when(balance.getId()).thenReturn(3L);
        when(item.getId()).thenReturn(2L);
        when(item.getBaseUnit()).thenReturn(InventoryUnit.EA);
        when(item.getItemKind()).thenReturn(ItemKind.RETAIL);
        when(item.getCreatedAt()).thenReturn(LocalDateTime.of(1900, 1, 1, 0, 0));
        when(movements.sumTurnoverOpeningQuantity(eq(3L), anyLong(), any())).thenReturn(BigDecimal.ZERO);
        when(movements.findTurnoverMovements(eq(3L), anyLong(), any(), any())).thenReturn(List.of());
        when(settings.findByItem_Id(2)).thenReturn(Optional.empty());
    }
    void custom(String formula) {
        TurnoverSetting setting = mock(TurnoverSetting.class);
        when(setting.getTemplateCode()).thenReturn(TurnoverTemplate.CUSTOM);
        when(setting.getCustomFormula()).thenReturn(formula);
        when(settings.findByItem_Id(2)).thenReturn(Optional.of(setting));
    }
    com.stockflow.stockflow.recommendation.dto.TurnoverResponse.Metrics read() {
        return service.get(mock(AccountPrincipal.class), 1, 2, "2026-12-01", "2026-12-13");
    }
    @Test void 마감자료없음은영평균과영분모보다우선한다() {
        custom("1 / 0");
        when(item.getCreatedAt()).thenReturn(LocalDateTime.of(2026, 12, 14, 0, 0));
        TurnoverResponse.Metrics result = read();
        assertThat(result.unavailableReason()).isEqualTo("NO_CLOSING_STOCK_DATA");
        assertThat(result.turnover()).isNull();
        assertThat(result.averageClosingStock()).isNull();
    }
    @Test void 정확한영평균은영분모보다우선한다() {
        custom("1 / 0");
        assertThat(read().unavailableReason()).isEqualTo("ZERO_AVERAGE_CLOSING_STOCK");
        assertThat(read().turnover()).isNull();
    }
    @Test void 양수평균에서정확한영분모를구분한다() {
        when(movements.sumTurnoverOpeningQuantity(eq(3L), anyLong(), any())).thenReturn(BigDecimal.TEN);
        custom("1 / (AVERAGE_CLOSING_STOCK / 3 * 3 - 10)");
        assertThat(read().unavailableReason()).isEqualTo("DIVISION_BY_ZERO");
        assertThat(read().turnover()).isNull();
    }
    @Test void 반올림하면영인분모는산출가능하다() {
        when(movements.sumTurnoverOpeningQuantity(eq(3L), anyLong(), any())).thenReturn(BigDecimal.TEN);
        custom("1 / 0.00001");
        assertThat(read().turnover()).isEqualByComparingTo("100000");
        assertThat(read().unavailableReason()).isNull();
    }
    @Test void 반올림하면영인평균도정확한값으로계산한다() {
        StockMovementRepository.TurnoverMovement movement = mock(StockMovementRepository.TurnoverMovement.class);
        when(movement.getBusinessDate()).thenReturn(LocalDate.of(2026, 12, 13));
        when(movement.getQuantityDelta()).thenReturn(1L);
        when(movements.findTurnoverMovements(eq(3L), anyLong(), any(), any())).thenReturn(List.of(movement));
        custom("1 / AVERAGE_CLOSING_STOCK");
        TurnoverResponse.Metrics result = service.get(mock(AccountPrincipal.class), 1, 2, "1900-01-01", "2026-12-13");
        assertThat(result.averageClosingStock()).isEqualByComparingTo("0");
        assertThat(result.turnover()).isPositive();
        assertThat(result.unavailableReason()).isNull();
    }
    @Test void 기본수식의정상영은숫자와null사유를반환한다() {
        when(movements.sumTurnoverOpeningQuantity(eq(3L), anyLong(), any())).thenReturn(BigDecimal.TEN);
        assertThat(read().turnover()).isEqualByComparingTo("0");
        assertThat(read().unavailableReason()).isNull();
        assertThat(read().numerator()).isEqualByComparingTo("0");
    }
    @Test void 판매분자와반올림전평균으로기존회전율을유지한다() {
        StockMovementRepository.TurnoverMovement sale = mock(StockMovementRepository.TurnoverMovement.class);
        when(sale.getBusinessDate()).thenReturn(LocalDate.of(2026, 12, 1));
        when(sale.getMovementType()).thenReturn(com.stockflow.stockflow.inventory.enums.MovementType.SALE);
        when(sale.getQuantityDelta()).thenReturn(-10L);
        StockMovementRepository.TurnoverMovement issue = mock(StockMovementRepository.TurnoverMovement.class);
        when(issue.getBusinessDate()).thenReturn(LocalDate.of(2026, 12, 3));
        when(issue.getQuantityDelta()).thenReturn(-2L);
        when(movements.sumTurnoverOpeningQuantity(eq(3L), anyLong(), any())).thenReturn(BigDecimal.valueOf(14));
        when(movements.findTurnoverMovements(eq(3L), anyLong(), any(), any())).thenReturn(List.of(sale, issue));
        TurnoverResponse.Metrics result = service.get(mock(AccountPrincipal.class), 1, 2, "2026-12-01", "2026-12-03");
        assertThat(result.averageClosingStock()).isEqualByComparingTo("3.3333");
        assertThat(result.turnover()).isEqualByComparingTo("3");
        assertThat(result.netSales()).isEqualTo(10);
        assertThat(result.unavailableReason()).isNull();
    }
}
