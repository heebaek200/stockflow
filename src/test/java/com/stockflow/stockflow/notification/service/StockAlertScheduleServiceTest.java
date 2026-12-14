package com.stockflow.stockflow.notification.service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow.inventory.repository.StockBalanceRepository;
import com.stockflow.stockflow.notification.dto.StockAlertCandidate;
import com.stockflow.stockflow.notification.enums.NotificationType;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class StockAlertScheduleServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-14T01:01:00Z");

    /** 예약 시각에 맞은 지속 경고에 대해 한국 날짜 키로 알림 생성을 요청한다. */
    @Test
    void createsDailyAlertForCurrentStockStateAtConfiguredTime() {
        StockBalanceRepository balances = mock(StockBalanceRepository.class);
        NotificationCreationService notifications = mock(NotificationCreationService.class);
        StockAlertCandidate candidate = new StockAlertCandidate(
                1L, 2L, 3L, NotificationType.STOCK_SHORTAGE, false, true);
        when(balances.findStockAlertsDueBefore(LocalTime.of(10, 1))).thenReturn(List.of(candidate));
        StockAlertScheduleService service = new StockAlertScheduleService(
                balances, notifications, Clock.fixed(NOW, ZoneOffset.UTC));

        service.createDueStockAlerts();

        verify(balances).findStockAlertsDueBefore(LocalTime.of(10, 1));
        verify(notifications).createStockAlert(1L, 2L, 3L, NotificationType.STOCK_SHORTAGE,
                LocalDate.of(2026, 12, 14), LocalDateTime.ofInstant(NOW, ZoneOffset.UTC), false, true);
    }
}
