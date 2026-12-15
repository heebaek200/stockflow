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

        // 과거 관측과 오늘 소비량에 동일한 품목별 소비 기준을 적용한다.
        MovementType consumptionType = consumptionType(item);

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

    /**
     * 오늘의 소비 입력 마감 여부를 확인한다.
     * 마감 기록이 없거나 마감을 해제했다면 미마감으로 처리한다.
     */
    boolean isClosedToday(long storeId, LocalDate today) {
        return usageDays.findByStore_IdAndBusinessDate(storeId, today)
                .map(day -> day.getClosedAt() != null)
                .orElse(false);
    }

    /**
     * 현재고에 이미 반영된 오늘의 유효 소비량을 조회한다.
     * 판매 정정·취소는 기존 소비량 집계 쿼리에서 반영한다.
     */
    BigDecimal consumedToday(StockBalance balance, LocalDate today) {

        // 현재고를 조회한 시점과 동일한 재고 버전까지만 집계한다.
        // 오늘 이후의 기록이 포함되지 않도록 내일을 종료 경계로 사용한다.
        return movements.findRecommendationConsumption(
                        balance.getId(),
                        balance.getVersion(),
                        consumptionType(balance.getItem()),
                        today,
                        today.plusDays(1))
                .stream()
                .map(DailyConsumption::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * 품목 유형에 따라 추천 계산에 사용할 소비 이력을 결정한다.
     * 과거 관측량과 오늘의 유효 소비량에 동일한 기준을 적용한다.
     */
    private static MovementType consumptionType(Item item) {
        return switch (item.getItemKind()) {
            case RETAIL -> MovementType.SALE;
            case INGREDIENT -> MovementType.CONSUMPTION_ISSUE;
        };
    }
}