package com.stockflow.stockflow.notification.service;

import com.stockflow.stockflow.inventory.repository.StockBalanceRepository;
import com.stockflow.stockflow.notification.dto.StockAlertCandidate;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.*;

/** 점포별 시각에 이어지고 있는 재고 경고 알림을 하루 한 번 생성한다. */
@RequiredArgsConstructor
@Service
public class StockAlertScheduleService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final StockBalanceRepository balances;
    private final StockAlertProcessor stockAlertProcessor;
    private final Clock clock;

    /** 매분 실행해 점포 발송 시각이 지난 뒤 현재 경고 상태를 당일 한 번 생성한다. */
    @Scheduled(cron = "0 * * * * *", zone = "Asia/Seoul")
    public void createDueStockAlerts() {
        ZonedDateTime localNow = clock.instant().atZone(BUSINESS_ZONE);
        int currentMinute = localNow.getHour() * 60 + localNow.getMinute();

        for (StockAlertCandidate candidate :
                balances.findStockAlertsDueBefore(currentMinute)) {
            stockAlertProcessor.processStockAlert(
                    candidate.ownerId(), candidate.storeId(), candidate.itemId());
        }
    }
}
