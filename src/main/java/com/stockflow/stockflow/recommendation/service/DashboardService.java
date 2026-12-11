package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository.MonthlySales;
import com.stockflow.stockflow.recommendation.dto.DashboardResponse;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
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
    public record MonthRange(YearMonth from, YearMonth to) {}

    /** 요청마다 최신 배정·권한·이용권을 검사한 뒤 단일 집계 쿼리를 실행한다. */
    @Transactional(readOnly = true)
    public DashboardResponse get(AccountPrincipal principal, long storeId, String fromMonth, String toMonth) {
        authorization.require(principal, storeId, StoreAuthorization.Permission.DASHBOARD);
        MonthRange range = range(fromMonth, toMonth, clock);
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

    /** 월은 함께 지정하며 모두 생략하면 한국 시간의 이번 달을 포함한 6개월이다. */
    public static MonthRange range(String from, String to, Clock clock) {
        if (from == null && to == null) {
            YearMonth current = YearMonth.now(clock.withZone(ZoneId.of("Asia/Seoul")));
            return new MonthRange(current.minusMonths(5), current);
        }
        if (from == null || to == null) throw new InvalidFieldException(from == null ? "fromMonth" : "toMonth",
                FieldErrorCode.REQUIRED, "시작 월과 종료 월을 함께 지정해 주세요.");
        YearMonth first = parse(from, "fromMonth"), last = parse(to, "toMonth");
        if (first.isAfter(last)) throw new InvalidFieldException("fromMonth", FieldErrorCode.INVALID_VALUE,
                "시작 월은 종료 월보다 늦을 수 없습니다.");
        return new MonthRange(first, last);
    }
    private static YearMonth parse(String value, String field) {
        try {
            if (!value.matches("[0-9]{4}-[0-9]{2}")) throw new DateTimeParseException("월 형식 오류", value, 0);
            return YearMonth.parse(value);
        } catch (DateTimeParseException exception) {
            throw new InvalidFieldException(field, FieldErrorCode.INVALID_FORMAT, "YYYY-MM 형식의 유효한 월을 입력해 주세요.");
        }
    }
}
