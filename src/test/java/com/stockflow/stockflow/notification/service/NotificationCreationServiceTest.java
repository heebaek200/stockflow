package com.stockflow.stockflow.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.notification.entity.EmailDelivery;
import com.stockflow.stockflow.notification.entity.Notification;
import com.stockflow.stockflow.notification.entity.StockMailSnapshot;
import com.stockflow.stockflow.notification.enums.NotificationType;
import com.stockflow.stockflow.notification.event.NotificationEmailRequested;
import com.stockflow.stockflow.notification.repository.EmailDeliveryRepository;
import com.stockflow.stockflow.notification.repository.NotificationRepository;
import com.stockflow.stockflow.store.entity.Store;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class NotificationCreationServiceTest {

    @Test
    void savesNotificationAndEmailDeliveryBeforePublishingWhenEmailIsEnabled() {
        NotificationRepository notifications = mock(NotificationRepository.class);
        EmailDeliveryRepository deliveries = mock(EmailDeliveryRepository.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        EntityManager entityManager = mock(EntityManager.class);
        Notification notification = mock(Notification.class);
        when(notification.getId()).thenReturn(10L);
        when(notifications.findLockedByOwnerIdAndEventKey(1L, "stock:2:item:3:STOCK_SHORTAGE:2026-12-14"))
                .thenReturn(Optional.empty());
        when(notifications.save(any(Notification.class))).thenReturn(notification);
        when(deliveries.findLockedByNotificationId(10L)).thenReturn(Optional.empty());
        when(entityManager.getReference(Owner.class, 1L)).thenReturn(mock(Owner.class));
        when(entityManager.getReference(Store.class, 2L)).thenReturn(mock(Store.class));
        when(entityManager.getReference(Item.class, 3L)).thenReturn(mock(Item.class));
        NotificationCreationService service = new NotificationCreationService(
                notifications, deliveries, events, entityManager);

        service.createStockAlert(1L, 2L, 3L, NotificationType.STOCK_SHORTAGE,
                LocalDate.of(2026, 12, 14), LocalDateTime.of(2026, 12, 14, 1, 0), true, new StockMailSnapshot("종이컵", 2, 5, InventoryUnit.EA));

        verify(notifications).save(any(Notification.class));
        ArgumentCaptor<EmailDelivery> delivery = ArgumentCaptor.forClass(EmailDelivery.class);
        verify(deliveries).save(delivery.capture());
        assertThat(delivery.getValue().stockSnapshot()).isEqualTo(
                new StockMailSnapshot("종이컵", 2, 5, InventoryUnit.EA));
        verify(events).publishEvent(new NotificationEmailRequested(10L));
    }

    @Test
    void doesNotCreateEmailDeliveryWhenOnlyHeaderChannelIsEnabled() {
        NotificationRepository notifications = mock(NotificationRepository.class);
        EmailDeliveryRepository deliveries = mock(EmailDeliveryRepository.class);
        ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
        EntityManager entityManager = mock(EntityManager.class);
        when(notifications.findLockedByOwnerIdAndEventKey(1L, "stock:2:item:3:STOCK_SHORTAGE:2026-12-14"))
                .thenReturn(Optional.empty());
        when(notifications.save(any(Notification.class))).thenReturn(mock(Notification.class));
        when(entityManager.getReference(Owner.class, 1L)).thenReturn(mock(Owner.class));
        when(entityManager.getReference(Store.class, 2L)).thenReturn(mock(Store.class));
        when(entityManager.getReference(Item.class, 3L)).thenReturn(mock(Item.class));
        NotificationCreationService service = new NotificationCreationService(
                notifications, deliveries, events, entityManager);

        service.createStockAlert(1L, 2L, 3L, NotificationType.STOCK_SHORTAGE,
                LocalDate.of(2026, 12, 14), LocalDateTime.of(2026, 12, 14, 1, 0), true, null);

        verify(notifications).save(any(Notification.class));
        verify(deliveries, never()).save(any(EmailDelivery.class));
        verify(events, never()).publishEvent(any());
    }
}
