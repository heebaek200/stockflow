package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository.MonthlySales;
import com.stockflow.stockflow.recommendation.dto.DashboardResponse;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 저장된 판매 증감 이력을 한 번 집계하고 기록 없는 한국 업무 월을 채운다. */
@Service
@RequiredArgsConstructor
public class DashboardService {
    private final StoreAuthorization authorization;
    private final StockMovementRepository movements;
    private final Clock clock;

    /** 요청마다 최신 배정·권한·이용권을 검사한 뒤 단일 집계 쿼리를 실행한다. */
    @Transactional(readOnly = true)
    public DashboardResponse get(AccountPrincipal principal, long storeId, String fromMonth, String toMonth) {
        authorization.require(principal, storeId, StoreAuthorization.Permission.DASHBOARD);
        // 공통 월 범위 검증을 적용하고 기본 조회 기간은 최근 6개월로 유지한다.
        MonthRange range = MonthRange.of(fromMonth, toMonth, clock);
        List<MonthlySales> aggregates = movements.aggregateMonthlySales(storeId,
                range.from().atDay(1), range.to().plusMonths(1).atDay(1));
        Map<YearMonth, List<DashboardResponse.ItemSales>> items = new HashMap<>();
        Map<YearMonth, Long> revenue = new HashMap<>();
        for (MonthlySales aggregate : aggregates) {
            YearMonth month = YearMonth.of(aggregate.getSalesYear(), aggregate.getSalesMonth());
            items.computeIfAbsent(month, ignored -> new ArrayList<>()).add(new DashboardResponse.ItemSales(
                    aggregate.getItemId(), aggregate.getItemName(), aggregate.getUnit(), aggregate.getQuantity()));
            revenue.merge(month, aggregate.getRevenue(), Math::addExact);
        }
        List<DashboardResponse.Month> months = new ArrayList<>();
        for (YearMonth month = range.from(); !month.isAfter(range.to()); month = month.plusMonths(1)) {
            months.add(new DashboardResponse.Month(month.toString(), revenue.getOrDefault(month, 0L),
                    List.copyOf(items.getOrDefault(month, List.of()))));
        }
        return new DashboardResponse(List.copyOf(months));
    }

}
