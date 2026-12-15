package com.stockflow.stockflow.notification.service;

import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.billing.repository.EntitlementRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 점주의 현재 최종 이용권 만료일을 다시 확인한 뒤 예정 알림을 생성한다. */
@RequiredArgsConstructor
@Service
public class EntitlementExpiryProcessor {

    private static final List<Integer> REMINDER_DAYS = List.of(7, 3, 1);
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final EntitlementRepository entitlements;
    private final NotificationCreationService notifications;
    private final EntityManager entityManager;
    private final Clock clock;

    /** 점주를 잠근 뒤 최신 최종 만료일을 기준으로 오늘의 7·3·1일 알림을 생성한다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void processEntitlementExpiry(long ownerId) {
        Owner owner = entityManager.find(Owner.class, ownerId, LockModeType.PESSIMISTIC_WRITE);
        if (owner == null) {
            return;
        }

        Instant now = clock.instant();
        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        LocalDate todayKorea = now.atZone(BUSINESS_ZONE).toLocalDate();
        LocalDateTime latest = entitlements.findLatestUnexpiredExpiresAt(ownerId, nowUtc);
        if (latest == null) {
            return;
        }

        LocalDate finalExpiryDateKorea = latest.atZone(ZoneOffset.UTC)
                .withZoneSameInstant(BUSINESS_ZONE)
                .toLocalDate();
        for (int daysBefore : REMINDER_DAYS) {
            if (finalExpiryDateKorea.minusDays(daysBefore).equals(todayKorea)) {
                notifications.createEntitlementExpiryAlert(ownerId, latest, daysBefore, nowUtc, true);
            }
        }
    }
}
