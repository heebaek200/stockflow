package com.stockflow.stockflow.notification.service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow.billing.dto.EntitlementExpiryCandidate;
import com.stockflow.stockflow.billing.repository.EntitlementRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class EntitlementExpiryScheduleServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-14T00:00:00Z");

    /** 최종 만료 7일·3일·1일 전 한국 오전 9시 경계에서 각 알림을 생성한다. */
    @ParameterizedTest
    @ValueSource(ints = {7, 3, 1})
    void createsExpiryAlertAtEachContractedDay(int daysBefore) {
        EntitlementRepository entitlements = mock(EntitlementRepository.class);
        NotificationCreationService notifications = mock(NotificationCreationService.class);
        LocalDateTime nowUtc = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);
        LocalDateTime finalExpiresAt = nowUtc.plusDays(daysBefore);
        when(entitlements.findLatestFutureExpiresAtByOwner(nowUtc))
                .thenReturn(List.of(new EntitlementExpiryCandidate(1L, finalExpiresAt)));
        EntitlementExpiryScheduleService service = new EntitlementExpiryScheduleService(
                entitlements, notifications, Clock.fixed(NOW, ZoneOffset.UTC));

        service.createDueEntitlementExpiryAlerts();

        verify(notifications).createEntitlementExpiryAlert(1L, finalExpiresAt,
                daysBefore, nowUtc, true);
    }

    /** 최종 만료일이 변경되어 오늘이 7·3·1일 경계가 아니면 이전 일정의 알림을 만들지 않는다. */
    @Test
    void skipsOldExpiryDateWhenCurrentFinalExpiryHasNoReminderBoundaryToday() {
        EntitlementRepository entitlements = mock(EntitlementRepository.class);
        NotificationCreationService notifications = mock(NotificationCreationService.class);
        LocalDateTime nowUtc = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);
        LocalDateTime changedFinalExpiresAt = nowUtc.plusDays(6);
        when(entitlements.findLatestFutureExpiresAtByOwner(nowUtc))
                .thenReturn(List.of(new EntitlementExpiryCandidate(1L, changedFinalExpiresAt)));
        EntitlementExpiryScheduleService service = new EntitlementExpiryScheduleService(
                entitlements, notifications, Clock.fixed(NOW, ZoneOffset.UTC));

        service.createDueEntitlementExpiryAlerts();

        verify(notifications, never()).createEntitlementExpiryAlert(
                1L, changedFinalExpiresAt, 7, nowUtc, true);
        verify(notifications, never()).createEntitlementExpiryAlert(
                1L, changedFinalExpiresAt, 3, nowUtc, true);
        verify(notifications, never()).createEntitlementExpiryAlert(
                1L, changedFinalExpiresAt, 1, nowUtc, true);
    }
}
