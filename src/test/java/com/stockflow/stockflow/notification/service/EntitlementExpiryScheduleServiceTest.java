package com.stockflow.stockflow.notification.service;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow.billing.dto.EntitlementExpiryCandidate;
import com.stockflow.stockflow.billing.repository.EntitlementRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class EntitlementExpiryScheduleServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-14T00:00:00Z");

    /** 후보 조회 결과의 점주별 처리를 별도 트랜잭션 서비스에 위임한다. */
    @Test
    void delegatesEachCandidateOwnerToProcessor() {
        EntitlementRepository entitlements = mock(EntitlementRepository.class);
        EntitlementExpiryProcessor processor = mock(EntitlementExpiryProcessor.class);
        LocalDateTime nowUtc = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);
        when(entitlements.findLatestFutureExpiresAtByOwner(nowUtc)).thenReturn(List.of(
                new EntitlementExpiryCandidate(1L, nowUtc.plusDays(7)),
                new EntitlementExpiryCandidate(2L, nowUtc.plusDays(30))));
        EntitlementExpiryScheduleService service = new EntitlementExpiryScheduleService(
                entitlements, processor, Clock.fixed(NOW, ZoneOffset.UTC));

        service.createDueEntitlementExpiryAlerts();

        verify(processor).processEntitlementExpiry(1L);
        verify(processor).processEntitlementExpiry(2L);
    }

    /** 후보가 없으면 프로세서도 호출하지 않는다. */
    @Test
    void doesNothingWhenThereAreNoCandidates() {
        EntitlementRepository entitlements = mock(EntitlementRepository.class);
        EntitlementExpiryProcessor processor = mock(EntitlementExpiryProcessor.class);
        LocalDateTime nowUtc = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);
        when(entitlements.findLatestFutureExpiresAtByOwner(nowUtc)).thenReturn(List.of());
        EntitlementExpiryScheduleService service = new EntitlementExpiryScheduleService(
                entitlements, processor, Clock.fixed(NOW, ZoneOffset.UTC));

        service.createDueEntitlementExpiryAlerts();

        verifyNoInteractions(processor);
    }
}
