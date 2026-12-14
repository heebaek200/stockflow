package com.stockflow.stockflow.notification.service;

import com.stockflow.stockflow.inventory.repository.StockBalanceRepository;
import com.stockflow.stockflow.notification.dto.StockAlertCandidate;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 점포별 시각에 이어지고 있는 재고 경고 알림을 하루 한 번 생성한다. */
@RequiredArgsConstructor
@Service
public class StockAlertScheduleService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final StockBalanceRepository balances;
    private final NotificationCreationService notifications;
    private final Clock clock;

    /** 매분 실행해 점포 발송 시각이 지난 뒤 현재 경고 상태를 당일 한 번 생성한다. */
    @Scheduled(cron = "0 * * * * *", zone = "Asia/Seoul")
    @Transactional
    public void createDueStockAlerts() {
        Instant now = clock.instant();
        ZonedDateTime localNow = now.atZone(BUSINESS_ZONE);
        LocalDateTime notifiedAt = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        for (StockAlertCandidate candidate : balances.findStockAlertsDueBefore(localNow.toLocalTime())) {
            notifications.createStockAlert(candidate.ownerId(), candidate.storeId(), candidate.itemId(),
                    candidate.type(), localNow.toLocalDate(), notifiedAt,
                    candidate.headerVisible(), candidate.emailEnabled());
        }
    }
}
