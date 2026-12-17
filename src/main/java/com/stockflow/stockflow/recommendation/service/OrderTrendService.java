package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.ordering.repository.PurchaseOrderLineRepository;
import com.stockflow.stockflow.ordering.repository.PurchaseOrderLineRepository.MonthlyOrderQuantity;
import com.stockflow.stockflow.recommendation.dto.OrderTrendResponse;
import com.stockflow.stockflow.recommendation.dto.OrderTrendResponse.ActualOrder;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 점주가 소유한 점포의 품목별 실제 발주량을 월별로 조회한다.
 * 실입고량과 추천 발주량은 집계에 포함하지 않는다.
 */
@Service
@RequiredArgsConstructor
public class OrderTrendService {

    // 과도한 조회 범위와 응답 데이터 생성을 방지한다.
    private static final int MAX_MONTHS = 24;

    private final RecommendationReadAccess readAccess;
    private final ItemRepository items;
    private final PurchaseOrderLineRepository orderLines;
    private final Clock clock;

    /** 점포 소유권과 조회 기간을 검증하고 월별 발주 추세를 반환한다. */
    @Transactional(readOnly = true)
    public OrderTrendResponse get(
            AccountPrincipal principal,
            long storeId,
            long itemId,
            String fromMonth,
            String toMonth) {

        // 추천 이력과 동일한 공통 조회 권한을 적용한다.
        // 소유 점주는 이용권 만료 이후에도 과거 발주량을 조회할 수 있다.
        long ownerId = readAccess.requireOwner(principal, storeId);

        // 다른 점포의 품목은 차단하고 논리 삭제된 품목은 조회를 허용한다.
        Item item = items.findByStore_IdAndId(storeId, itemId)
                .orElseThrow(() ->
                        new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        // 기존 대시보드의 공통 월 범위 검증을 재사용한다.
        MonthRange range = validateRange(fromMonth, toMonth);

        // 시작 월의 첫날부터 종료 월의 마지막 날까지 한 번에 집계한다.
        List<MonthlyOrderQuantity> aggregates =
                orderLines.findMonthlyOrderQuantities(
                        ownerId,
                        storeId,
                        itemId,
                        range.from().atDay(1),
                        range.to().atEndOfMonth());

        // 발주 당시 기록된 기준 단위가 일치하는지 확인한다.
        InventoryUnit unit = resolveUnit(aggregates, item.getBaseUnit());

        // 발주 기록이 없는 월을 포함하여 월별 응답을 구성한다.
        List<ActualOrder> actualOrders = buildMonthlyOrders(
                range, aggregates);

        return new OrderTrendResponse(itemId, unit, actualOrders);
    }

    /**
     * 공통 월 범위 검증 후 발주 추세 전용 조회 조건을 검사한다.
     * 미래 월을 제외하고 시작 월과 종료 월을 포함해 최대 24개월만 허용한다.
     */
    private MonthRange validateRange(String fromMonth, String toMonth) {

        // 월 형식, DB 지원 연도, 기간 역전 및 기본 조회 기간을 검사한다.
        MonthRange range = MonthRange.of(fromMonth, toMonth, clock);

        // 한국 업무 월을 기준으로 미래 발주 추세 조회를 차단한다.
        YearMonth currentMonth = YearMonth.now(
                clock.withZone(ZoneId.of("Asia/Seoul")));

        if (range.to().isAfter(currentMonth)) {
            throw new InvalidFieldException(
                    "toMonth",
                    FieldErrorCode.INVALID_VALUE,
                    "미래 월은 조회할 수 없습니다.");
        }

        // 시작 월을 첫 달로 세므로 허용 개월 수에서 1을 뺀다.
        // 연도가 달라져도 YearMonth가 자동으로 계산한다.
        if (range.to().isAfter(range.from().plusMonths(MAX_MONTHS - 1))) {
            throw new InvalidFieldException(
                    "toMonth",
                    FieldErrorCode.OUT_OF_RANGE,
                    "발주 추세는 최대 %d개월까지 조회할 수 있습니다.".formatted(MAX_MONTHS));
        }

        return range;
    }

    /** 조회 기간의 발주 당시 기준 단위를 확인한다. */
    private InventoryUnit resolveUnit(
            List<MonthlyOrderQuantity> aggregates,
            InventoryUnit currentUnit) {

        // 발주 기록이 없는 경우 현재 품목의 기준 단위를 사용한다.
        if (aggregates.isEmpty()) {
            return currentUnit;
        }

        InventoryUnit unit = aggregates.getFirst().getUnit();

        for (MonthlyOrderQuantity aggregate : aggregates) {

            // 단위가 누락되거나 서로 다르면 정확한 합산이 불가능하다.
            if (aggregate.getUnit() == null
                    || aggregate.getUnit() != unit) {
                throw new InvalidFieldException(
                        "itemId",
                        FieldErrorCode.INVALID_VALUE,
                        "발주 당시 기준 단위가 없거나 서로 다릅니다.");
            }
        }

        return unit;
    }

    /** 조회 기간의 모든 월을 생성하고 발주가 없는 월은 0으로 채운다. */
    private List<ActualOrder> buildMonthlyOrders(
            MonthRange range,
            List<MonthlyOrderQuantity> aggregates) {

        Map<YearMonth, Long> quantities = new HashMap<>();

        // DB 집계 결과를 연월별로 저장한다.
        for (MonthlyOrderQuantity aggregate : aggregates) {
            YearMonth month = YearMonth.of(
                    aggregate.getOrderYear(),
                    aggregate.getOrderMonth());

            quantities.put(month, validateQuantity(aggregate.getQuantity()));
        }

        List<ActualOrder> actualOrders = new ArrayList<>();

        // 시작 월부터 종료 월까지 오래된 순서로 응답을 구성한다.
        for (YearMonth month = range.from();
             !month.isAfter(range.to());
             month = month.plusMonths(1)) {

            // 해당 월에 활성 발주 기록이 없으면 0을 반환한다.
            actualOrders.add(new ActualOrder(
                    month.toString(),
                    quantities.getOrDefault(month, 0L)));
        }

        return List.copyOf(actualOrders);
    }

    /** 월별 합계가 API의 64비트 정수 응답 범위에 포함되는지 검사한다. */
    private long validateQuantity(BigDecimal quantity) {
        try {
            // 범위를 초과한 값이 잘못된 음수 등으로 변환되는 것을 방지한다.
            return quantity.longValueExact();
        } catch (ArithmeticException exception) {
            throw new InvalidFieldException(
                    "toMonth",
                    FieldErrorCode.OUT_OF_RANGE,
                    "월별 발주 수량이 허용 범위를 초과했습니다.");
        }
    }
}