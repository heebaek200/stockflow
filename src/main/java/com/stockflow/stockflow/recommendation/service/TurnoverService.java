package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.inventory.enums.ItemKind;
import com.stockflow.stockflow.inventory.enums.MovementType;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.inventory.repository.StockBalanceRepository;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository.TurnoverMovement;
import com.stockflow.stockflow.recommendation.dto.TurnoverResponse.Metrics;
import com.stockflow.stockflow.recommendation.dto.TurnoverResponse.Settings;
import com.stockflow.stockflow.recommendation.dto.TurnoverSettingsRequest;
import com.stockflow.stockflow.recommendation.entity.TurnoverSetting;
import com.stockflow.stockflow.recommendation.enums.TurnoverTemplate;
import com.stockflow.stockflow.recommendation.repository.TurnoverSettingRepository;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 점포별 이력 스냅샷에서 회전율을 산출하며 기존 재고와 판매를 변경하지 않는다. */
@Service
@RequiredArgsConstructor
public class TurnoverService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");
    private final StoreAuthorization authorization;
    private final ItemRepository items;
    private final StockBalanceRepository balances;
    private final StockMovementRepository movements;
    private final TurnoverSettingRepository settings;
    private final Clock clock;

    /** 현재고와 변동 이력을 동일한 반복 읽기 스냅샷에서 조회한다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Metrics get(AccountPrincipal principal, long storeId, long itemId, String fromDate, String toDate) {
        authorization.require(principal, storeId, StoreAuthorization.Permission.DASHBOARD);
        LocalDate from = date(fromDate, "fromDate"), to = date(toDate, "toDate");
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        if (to.isAfter(today)) throw new InvalidFieldException("toDate", FieldErrorCode.OUT_OF_RANGE,
                "조회 종료일은 한국 업무일 기준 오늘 이후일 수 없습니다.");
        if (from.isAfter(to)) throw new InvalidFieldException("fromDate", FieldErrorCode.OUT_OF_RANGE,
                "조회 시작일은 종료일 이후일 수 없습니다.");
        Item item = item(storeId, itemId);
        StockBalance balance = balances.findByStore_IdAndItem_Id(storeId, itemId).orElseThrow(TurnoverService::notFound);
        Settings setting = settings(item);
        BigDecimal opening = movements.sumTurnoverOpeningQuantity(balance.getId(), balance.getVersion(), from);
        List<TurnoverMovement> history = movements.findTurnoverMovements(balance.getId(), balance.getVersion(), from, to);
        long netSales = 0, consumption = 0;
        for (TurnoverMovement movement : history) {
            if (movement.getBusinessDate().isBefore(from)) continue;
            MovementType type = movement.getMovementType();
            if (type == MovementType.CORRECTION || type == MovementType.CANCELLATION) type = movement.getOriginalType();
            if (type == MovementType.SALE) netSales = Math.subtractExact(netSales, movement.getQuantityDelta());
            if (type == MovementType.CONSUMPTION_ISSUE) consumption = Math.subtractExact(consumption, movement.getQuantityDelta());
        }
        LocalDate registered = item.getCreatedAt().atOffset(ZoneOffset.UTC).atZoneSameInstant(BUSINESS_ZONE).toLocalDate();
        LocalDate start = from.isBefore(registered) ? registered : from;
        Value average = start.isAfter(to) ? null : average(opening, history, start, to, today, balance.getQuantity());
        BigDecimal numerator = setting.templateCode() == TurnoverTemplate.CUSTOM ? null
                : BigDecimal.valueOf(setting.templateCode() == TurnoverTemplate.NET_SALES ? netSales : consumption);
        BigDecimal turnover = null;
        String unavailableReason = average == null ? "NO_CLOSING_STOCK_DATA"
                : average.isZero() ? "ZERO_AVERAGE_CLOSING_STOCK" : null;
        if (average != null && !average.isZero()) {
            try {
                Value result = setting.templateCode() == TurnoverTemplate.CUSTOM
                        ? TurnoverFormula.evaluate(setting.customFormula(), Map.of("NET_SALES", Value.of(netSales),
                                "CONSUMPTION_ISSUES", Value.of(consumption), "AVERAGE_CLOSING_STOCK", average))
                        : new Value(numerator, BigDecimal.ONE).divide(average);
                turnover = result.display();
            } catch (ArithmeticException error) {
                // 문법 검증을 통과한 수식도 이 기간의 지표에서 분모가 정확히 0이면 산출 불가다.
                unavailableReason = "DIVISION_BY_ZERO";
            }
        }
        return new Metrics(itemId, item.getBaseUnit(), turnover, unavailableReason, numerator,
                average == null ? null : average.display(), netSales, consumption);
    }

    /** 기초 재고에 업무일별 증감을 누적하고 무변동 구간을 일수로 가중한다. */
    private Value average(BigDecimal opening, List<TurnoverMovement> history,
                          LocalDate start, LocalDate to, LocalDate today, long current) {
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal closing = opening;
        LocalDate cursor = start;
        for (TurnoverMovement movement : history) {
            LocalDate day = movement.getBusinessDate();
            if (!day.isBefore(start)) {
                total = total.add(closing.multiply(BigDecimal.valueOf(ChronoUnit.DAYS.between(cursor, day))));
                cursor = day;
            }
            closing = closing.add(BigDecimal.valueOf(movement.getQuantityDelta()));
        }
        if (to.equals(today)) {
            total = total.add(closing.multiply(BigDecimal.valueOf(ChronoUnit.DAYS.between(cursor, to))))
                    .add(BigDecimal.valueOf(current));
        } else {
            total = total.add(closing.multiply(BigDecimal.valueOf(ChronoUnit.DAYS.between(cursor, to) + 1)));
        }
        return new Value(total, BigDecimal.valueOf(ChronoUnit.DAYS.between(start, to) + 1));
    }

    @Transactional(readOnly = true)
    public Settings getSettings(AccountPrincipal principal, long storeId, long itemId) {
        owner(principal);
        authorization.require(principal, storeId, StoreAuthorization.Permission.STORE_READ);
        return settings(item(storeId, itemId));
    }

    /** 품목 잠금은 기존 재고 서비스와 같은 순서이며 동시 최초 저장도 직렬화한다. */
    @Transactional
    public Settings saveSettings(AccountPrincipal principal, long storeId, long itemId, TurnoverSettingsRequest request) {
        owner(principal);
        authorization.require(principal, storeId, StoreAuthorization.Permission.STORE_WRITE);
        Item item = items.findLockedByStore_IdAndId(storeId, itemId).orElseThrow(TurnoverService::notFound);
        if (item.getDeletedAt() != null) throw notFound();
        if (request.templateCode() == TurnoverTemplate.CUSTOM) TurnoverFormula.validate(request.customFormula());
        TurnoverSetting setting = settings.findByItem_Id(itemId).orElse(null);
        if (setting == null) setting = settings.save(TurnoverSetting.create(item, request.templateCode(), request.customFormula()));
        else setting.update(request.templateCode(), request.customFormula());
        return new Settings(setting.getTemplateCode(), setting.getCustomFormula());
    }

    private Item item(long storeId, long itemId) {
        return items.findByStore_IdAndIdAndDeletedAtIsNull(storeId, itemId).orElseThrow(TurnoverService::notFound);
    }
    private Settings settings(Item item) {
        return settings.findByItem_Id(item.getId()).map(setting -> new Settings(setting.getTemplateCode(), setting.getCustomFormula()))
                .orElseGet(() -> new Settings(item.getItemKind() == ItemKind.RETAIL
                        ? TurnoverTemplate.NET_SALES : TurnoverTemplate.CONSUMPTION_ISSUES, null));
    }
    private static void owner(AccountPrincipal principal) {
        if (principal.role() != AccountRole.OWNER) throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }
    private static BusinessException notFound() { return new BusinessException(ErrorCode.RESOURCE_NOT_FOUND); }
    private static LocalDate date(String text, String field) {
        if (text == null) throw new InvalidFieldException(field, FieldErrorCode.REQUIRED, "조회 일자를 입력해 주세요.");
        try {
            if (!text.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new DateTimeParseException("날짜 형식 오류", text, 0);
            return LocalDate.parse(text);
        } catch (DateTimeParseException error) {
            throw new InvalidFieldException(field, FieldErrorCode.INVALID_FORMAT, "YYYY-MM-DD 형식의 유효한 일자를 입력해 주세요.");
        }
    }
}
