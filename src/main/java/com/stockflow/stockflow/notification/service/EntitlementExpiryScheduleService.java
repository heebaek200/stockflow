package com.stockflow.stockflow.notification.service;

import com.stockflow.stockflow.billing.dto.EntitlementExpiryCandidate;
import com.stockflow.stockflow.billing.repository.EntitlementRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** 계정의 현재 최종 이용권 만료일을 기준으로 예정 알림을 생성한다. */
@RequiredArgsConstructor
@Service
public class EntitlementExpiryScheduleService {

    private final EntitlementRepository entitlements;
    private final EntitlementExpiryProcessor entitlementExpiryProcessor;
    private final Clock clock;

    /** 매일 한국 오전 9시에 현재 최종 만료일의 7·3·1일 경계를 처리한다. */
    @Scheduled(cron = "0 0 9 * * *", zone = "Asia/Seoul")
    public void createDueEntitlementExpiryAlerts() {
        Instant now = clock.instant();
        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);

        for (EntitlementExpiryCandidate candidate : entitlements.findLatestFutureExpiresAtByOwner(nowUtc)) {
            entitlementExpiryProcessor.processEntitlementExpiry(candidate.ownerId());
        }
    }
}
