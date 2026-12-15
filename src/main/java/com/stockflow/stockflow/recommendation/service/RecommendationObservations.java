package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.inventory.enums.MovementType;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository.DailyConsumption;
import com.stockflow.stockflow.inventory.repository.StoreUsageDayRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.NavigableMap;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 소유 점포와 품목 확인을 마친 현재고를 기준으로 추천용 소비 표본을 읽는다. */
@Component
@RequiredArgsConstructor
class RecommendationObservations {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final StockMovementRepository movements;
    private final StoreUsageDayRepository usageDays;

    /** 호출자가 읽은 현재고 버전까지의 소비와 마감일을 날짜순으로 반환한다. */
    NavigableMap<LocalDate, BigDecimal> load(StockBalance balance, LocalDate today, int lookbackDays) {
        Item item = balance.getItem();

        // UTC로 저장한 등록 시각을 한국 업무일로 바꾸고, 더 늦은 날부터 집계한다.
        LocalDate registeredOn = item.getCreatedAt().atOffset(ZoneOffset.UTC)
                .atZoneSameInstant(BUSINESS_ZONE).toLocalDate();
        LocalDate lookbackStart = today.minusDays(lookbackDays);
        LocalDate from = registeredOn.isAfter(lookbackStart) ? registeredOn : lookbackStart;

        // 오늘은 관측 대상에서 제외한다. 오늘 등록한 품목에는 과거 표본이 없다.
        if (!from.isBefore(today)) {
            return Collections.emptyNavigableMap();
        }

        // 판매 품목은 판매량, 원재료는 직접 소비 출고량만 반영한다.
        MovementType consumptionType = switch (item.getItemKind()) {
            case RETAIL -> MovementType.SALE;
            case INGREDIENT -> MovementType.CONSUMPTION_ISSUE;
        };

        NavigableMap<LocalDate, BigDecimal> observations = new TreeMap<>();
        for (DailyConsumption day : movements.findRecommendationConsumption(
                balance.getId(), balance.getVersion(), consumptionType, from, today)) {
            observations.put(day.getBusinessDate(), day.getQuantity());
        }

        // 소비가 없는 마감일만 0으로 채운다. 이미 관측된 소비량은 덮어쓰지 않는다.
        for (LocalDate closedOn : usageDays.findClosedBusinessDates(balance.getStore().getId(), from, today)) {
            observations.putIfAbsent(closedOn, BigDecimal.ZERO);
        }
        return Collections.unmodifiableNavigableMap(observations);
    }
}