package com.stockflow.stockflow.inventory.service;


import com.stockflow.stockflow.inventory.entity.Stocktake;
import com.stockflow.stockflow.inventory.entity.StockMovement;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.inventory.dto.InventoryResponse;
import com.stockflow.stockflow.inventory.dto.StocktakeRequest;
import com.stockflow.stockflow.inventory.dto.StocktakeResponse;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.inventory.repository.StocktakeRepository;
import java.time.Instant;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 실사를 등록하고 소유 점주에게 점포별 실사 이력을 제공한다. */
@Service
@RequiredArgsConstructor
public class StocktakeService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final StoreAuthorization authorization;
    private final ItemRepository items;
    private final StocktakeRepository stocktakes;
    private final StockChangeService changes;
    private final Clock clock;

    /**
     * 유효 이용권의 소유 점주 또는 소속 점원이 확인한 실물 수량을 저장한다.
     *
     * 공통 서비스는 현재고 잠금 안에서 시작 버전을 비교한다.
     * 버전이 일치할 때만 실사, 현재고와 변동 이력을 같은 트랜잭션에 반영한다.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StocktakeResponse.Created create(AccountPrincipal principal, long storeId,
                                            StocktakeRequest.Create request) {
        authorization.require(principal, storeId, StoreAuthorization.Permission.STORE_WRITE);

        // 품목 잠금을 기다리는 시간이 기록 시각에 앞서도록 먼저 잠금을 확보한다.
        boolean active = items.findLockedDeletionFlag(storeId, request.itemId()).orElse(1) == 0;
        if (!active) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }

        Instant countedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        StockMovement movement = changes.applyStocktake(principal, storeId, request.itemId(),
                request.expectedVersion(), request.countedQuantity(), countedAt);

        // POST 계약의 ID는 변동에 연결된 원본 실사 기록의 ID다.
        return new StocktakeResponse.Created(
                movement.getStocktake().getId(),
                InventoryResponse.Stock.from(movement.getStockBalance()));
    }

    /** 소유 점주에게 한국 업무일과 품목 조건으로 실사 이력을 반환한다. */
    @Transactional(readOnly = true)
    public StocktakeResponse.History list(AccountPrincipal principal, long storeId,
                                          LocalDate fromDate, LocalDate toDate, Long itemId,
                                          PaginationRequest pagination) {
        if (principal.role() != AccountRole.OWNER) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        authorization.require(principal, storeId, StoreAuthorization.Permission.STORE_READ);

        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new InvalidFieldException("toDate", FieldErrorCode.INVALID_VALUE,
                    "종료일은 시작일과 같거나 이후여야 합니다.");
        }

        LocalDateTime fromUtc = fromDate == null ? null : dayStartUtc(fromDate);
        // 종료일 다음 날의 한국 시간 자정 미만으로 조회해 종료일 전체를 포함한다.
        LocalDateTime toUtc = toDate == null ? null : dayStartUtc(toDate.plusDays(1));
        Page<Stocktake> result = stocktakes.findHistory(storeId, fromUtc, toUtc, itemId,
                pagination.toPageRequest());

        return new StocktakeResponse.History(
                result.map(StocktakeResponse.Entry::from).getContent(),
                pagination.page(), pagination.size(), result.getTotalElements());
    }

    /** 한국 업무일의 시작을 DB 조회 기준인 UTC 시각으로 변환한다. */
    private static LocalDateTime dayStartUtc(LocalDate date) {
        return date.atStartOfDay(BUSINESS_ZONE)
                .withZoneSameInstant(ZoneOffset.UTC)
                .toLocalDateTime();
    }
}
