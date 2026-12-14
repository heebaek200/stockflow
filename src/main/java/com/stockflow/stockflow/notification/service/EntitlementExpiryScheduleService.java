package com.stockflow.stockflow.notification.service;

import com.stockflow.stockflow.billing.dto.EntitlementExpiryCandidate;
import com.stockflow.stockflow.billing.repository.EntitlementRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 계정의 현재 최종 이용권 만료일을 기준으로 예정 알림을 생성한다. */
@RequiredArgsConstructor
@Service
public class EntitlementExpiryScheduleService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");
    private static final List<Integer> REMINDER_DAYS = List.of(7, 3, 1);

    private final EntitlementRepository entitlements;
    private final NotificationCreationService notifications;
    private final Clock clock;

    /** 매일 한국 오전 9시에 현재 최종 만료일의 7·3·1일 경계를 처리한다. */
    @Scheduled(cron = "0 0 9 * * *", zone = "Asia/Seoul")
    @Transactional
    public void createDueEntitlementExpiryAlerts() {
        Instant now = clock.instant();
        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        LocalDate todayKorea = now.atZone(BUSINESS_ZONE).toLocalDate();
        LocalDateTime notifiedAt = nowUtc;

        for (EntitlementExpiryCandidate candidate : entitlements.findLatestFutureExpiresAtByOwner(nowUtc)) {
            LocalDate finalExpiryDateKorea = candidate.finalExpiresAt()
                    .atZone(ZoneOffset.UTC)
                    .withZoneSameInstant(BUSINESS_ZONE)
                    .toLocalDate();
            for (int daysBefore : REMINDER_DAYS) {
                if (finalExpiryDateKorea.minusDays(daysBefore).equals(todayKorea)) {
                    notifications.createEntitlementExpiryAlert(candidate.ownerId(), candidate.finalExpiresAt(),
                            daysBefore, notifiedAt, true);
                }
            }
        }
    }
}
