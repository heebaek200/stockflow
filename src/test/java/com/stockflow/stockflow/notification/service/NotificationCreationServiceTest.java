package com.stockflow.stockflow.notification.service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow.notification.event.NotificationEmailRequested;
import com.stockflow.stockflow.notification.repository.EmailDeliveryRepository;
import com.stockflow.stockflow.notification.repository.NotificationRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

class NotificationCreationServiceTest {

    @Test
    void createsEmailDeliveryAndPublishesAfterCommitRequestWhenEmailIsEnabled() {
        NotificationRepository notifications = mock(NotificationRepository.class);
        EmailDeliveryRepository deliveries = mock(EmailDeliveryRepository.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        when(notifications.findIdByOwnerIdAndEventKey(1L, "stock:2:item:3:STOCK_SHORTAGE:2026-12-14"))
                .thenReturn(Optional.of(10L));
        NotificationCreationService service = new NotificationCreationService(notifications, deliveries, events);

        service.createStockAlert(1L, 2L, 3L,
                com.stockflow.stockflow.notification.enums.NotificationType.STOCK_SHORTAGE,
                LocalDate.of(2026, 12, 14), LocalDateTime.of(2026, 12, 14, 1, 0), true, true);

        verify(notifications).insertIfAbsent(1L, 2L, 3L, "STOCK_SHORTAGE",
                "stock:2:item:3:STOCK_SHORTAGE:2026-12-14", LocalDateTime.of(2026, 12, 14, 1, 0), true);
        verify(deliveries).insertIfAbsent(10L);
        verify(events).publishEvent(new NotificationEmailRequested(10L));
    }

    @Test
    void doesNotCreateEmailDeliveryWhenOnlyHeaderChannelIsEnabled() {
        NotificationRepository notifications = mock(NotificationRepository.class);
        EmailDeliveryRepository deliveries = mock(EmailDeliveryRepository.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        NotificationCreationService service = new NotificationCreationService(notifications, deliveries, events);

        service.createStockAlert(1L, 2L, 3L,
                com.stockflow.stockflow.notification.enums.NotificationType.STOCK_SHORTAGE,
                LocalDate.of(2026, 12, 14), LocalDateTime.of(2026, 12, 14, 1, 0), true, false);

        verify(deliveries, never()).insertIfAbsent(10L);
        verify(events, never()).publishEvent(org.mockito.ArgumentMatchers.any());
    }
}
