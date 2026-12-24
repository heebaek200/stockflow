package com.stockflow.stockflow.inventory.service;


import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.inventory.dto.InventoryResponse;
import com.stockflow.stockflow.inventory.dto.StockDeductionRequest;
import com.stockflow.stockflow.inventory.dto.StockDeductionResponse;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.entity.StockDeductionAttempt.Key;
import com.stockflow.stockflow.inventory.entity.StockMovement;
import com.stockflow.stockflow.inventory.enums.MovementType;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.inventory.repository.StockDeductionAttemptRepository;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository;
import jakarta.persistence.EntityManager;
import java.util.Map;
import java.time.Instant;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 판매·출고로 현재고를 차감하고, 소유 점주에게 판매 이력을 제공한다. */
@Service
@RequiredArgsConstructor
public class StockDeductionService {
    private final StoreAuthorization authorization;
    private final ItemRepository items;
    private final StockMovementRepository movements;
    private final StockChangeService changes;
    private final EntityManager entityManager;
    private final Clock clock;
    private final StockDeductionAttemptRepository attempts;
    private final StockAttemptService attemptService;

    /**
     * 판매 수량과 실제 금액을 기록하고 반영 직후 현재고를 반환한다.
     *
     * 품목을 잠근 상태에서 제안 단가를 읽고, 공통 재고 변경 서비스가
     * 같은 트랜잭션에서 현재고·버전·변동 이력을 저장한다.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StockDeductionResponse.Created createSale(
            AccountPrincipal principal, long storeId, String requestKey,
            StockDeductionRequest.Sale request) {
        authorization.require(principal, storeId, StoreAuthorization.Permission.STORE_WRITE);

        // DTO에서 정규화한 판매 금액을 포함하여 동일 요청 여부를 판단한다.
        return attemptService.execute(
                attempts,
                attemptKey(principal, storeId, "SALES", requestKey),
                () -> request.itemId() + "|" + request.quantity() + "|" + request.amount(),
                StockDeductionResponse.Created.class,
                StockDeductionResponse.Created::id,
                () -> saveSale(principal, storeId, request));
    }

    /** 최초 요청에 한해 판매 금액을 기록하고 현재고를 차감한다. */
    private StockDeductionResponse.Created saveSale(
            AccountPrincipal principal, long storeId, StockDeductionRequest.Sale request) {
        // 판매 시점의 제안 단가를 보존하기 위해 잠긴 품목에서 단가를 읽는다.
        Item item = lockActiveItem(storeId, request.itemId());

        // 당시 제안 단가와 사용자가 입력한 실제 판매 금액을 각각 보존한다.
        StockMovement.Source source = new StockMovement.Source(
                null, null, null, null, item.getDefaultSaleUnitPrice(), request.amount());

        // 차감량은 음수로 전달한다. 재고가 부족하면 공통 서비스가 저장 전에 거절한다.
        return deduct(principal, storeId, request.itemId(), request.quantity(), MovementType.SALE, source);
    }

    /** 소비 출고 또는 폐기·분실 출고를 기록하고 반영 직후 현재고를 반환한다. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StockDeductionResponse.Created createIssue(
            AccountPrincipal principal, long storeId, String requestKey,
            StockDeductionRequest.Issue request) {
        authorization.require(principal, storeId, StoreAuthorization.Permission.STORE_WRITE);

        // 소비 출고와 폐기·분실 출고를 구분하여 동일 요청 여부를 판단한다.
        return attemptService.execute(
                attempts,
                attemptKey(principal, storeId, "ISSUES", requestKey),
                () -> request.itemId() + "|" + request.quantity() + "|" + request.loss(),
                StockDeductionResponse.Created.class,
                StockDeductionResponse.Created::id,
                () -> saveIssue(principal, storeId, request));
    }

    /** 최초 요청에 한해 출고를 기록하고 현재고를 차감한다. */
    private StockDeductionResponse.Created saveIssue(
            AccountPrincipal principal, long storeId, StockDeductionRequest.Issue request) {
        // 잠금을 기다리는 동안 자정이 지나더라도, 잠금 획득 이후의 시각으로 출고를 기록한다.
        lockActiveItem(storeId, request.itemId());

        // 두 유형을 이력에 구분해 후속 추천·회전율 집계가 소비 출고만 집계할 수 있게 한다.
        MovementType type = request.loss() ? MovementType.OTHER_ISSUE : MovementType.CONSUMPTION_ISSUE;
        return deduct(principal, storeId, request.itemId(), request.quantity(), type,
                StockMovement.Source.none());
    }

    /** 소유 점주에게 한국 업무일·품목 조건에 맞는 원본 판매 목록을 반환한다. */
    @Transactional(readOnly = true)
    public StockDeductionResponse.History listSales(AccountPrincipal principal, long storeId,
                                                    LocalDate fromDate, LocalDate toDate, Long itemId,
                                                    PaginationRequest pagination) {
        requireOwnerRead(principal, storeId);
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new InvalidFieldException("toDate", FieldErrorCode.INVALID_VALUE,
                    "종료일은 시작일과 같거나 이후여야 합니다.");
        }

        // 페이지와 전체 건수는 원본 SALE을 기준으로 계산한다.
        Page<StockMovement> result = movements.findSales(storeId, MovementType.SALE, fromDate, toDate,
                itemId, pagination.toPageRequest());
        return new StockDeductionResponse.History(toSales(result.getContent()),
                pagination.page(), pagination.size(), result.getTotalElements());
    }

    /** 소유 점포에 속하는 판매 한 건의 최초 값과 유효 값을 반환한다. */
    @Transactional(readOnly = true)
    public StockDeductionResponse.Sale getSale(AccountPrincipal principal, long storeId, long saleId) {
        requireOwnerRead(principal, storeId);

        // 같은 점포의 변동이라도 SALE 유형이 아니면 판매 상세로 반환하지 않는다.
        StockMovement original = movements.findByIdAndStockBalance_Store_IdAndMovementType(
                        saleId, storeId, MovementType.SALE)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        return toSales(List.of(original)).getFirst();
    }

    /**
     * 같은 점포의 활성 품목을 잠그고 최신 상태를 반환한다.
     *
     * 판매와 출고는 이 잠금을 획득한 뒤 기록 시각을 정한다.
     * 현재고 잠금과 차감은 이어서 호출하는 공통 재고 변경 서비스에서 처리한다.
     */
    private Item lockActiveItem(long storeId, long itemId) {
        Item item = items.findLockedByStore_IdAndId(storeId, itemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        // 이미 조회된 품목이라도 잠금 획득 후 삭제 상태와 제안 단가를 다시 읽는다.
        entityManager.refresh(item);
        if (item.getDeletedAt() != null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }
        return item;
    }

    /** 공통 서비스에서 한 번 차감하고, 저장된 변동 ID와 그때의 현재고를 반환한다. */
    private StockDeductionResponse.Created deduct(AccountPrincipal principal, long storeId,
                                                  long itemId, long quantity, MovementType type,
                                                  StockMovement.Source source) {
        // 판매와 출고 모두 품목 잠금을 획득한 뒤 이 지점에서 기록 시각을 정한다.
        // 시각은 DATETIME(6)의 정밀도에 맞추고, 한국 업무일은 공통 서비스에서 계산한다.
        Instant occurredAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
        StockMovement movement = changes.apply(principal, storeId, itemId, type, -quantity, occurredAt, source);

        return new StockDeductionResponse.Created(
                movement.getId(), InventoryResponse.Stock.from(movement.getStockBalance()));
    }

    /** 판매 조회는 점주 역할을 먼저 확인하고 요청한 점포의 소유 범위를 검사한다. */
    private void requireOwnerRead(AccountPrincipal principal, long storeId) {
        // STORE_READ 자체는 소속 점원도 허용하므로 판매 조회의 역할 제한을 먼저 적용한다.
        if (principal.role() != AccountRole.OWNER) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        authorization.require(principal, storeId, StoreAuthorization.Permission.STORE_READ);
    }

    /** 선택한 원본 판매들의 정정·취소를 한 번에 읽어 응답을 조립한다. */
    private List<StockDeductionResponse.Sale> toSales(List<StockMovement> originals) {
        if (originals.isEmpty()) {
            return List.of();
        }

        // 현재 페이지의 원본 ID만 조회하고, 정정·취소를 원본별로 묶는다.
        List<Long> ids = originals.stream().map(StockMovement::getId).toList();
        List<StockMovement> revisions = movements.findByRevisesMovement_IdInAndMovementTypeInOrderByBalanceVersionAsc(
                ids, List.of(MovementType.CORRECTION, MovementType.CANCELLATION));
        Map<Long, List<StockMovement>> revisionsByOriginal = revisions.stream().collect(
                Collectors.groupingBy(revision -> revision.getRevisesMovement().getId()));

        return originals.stream()
                .map(original -> toSale(original, revisionsByOriginal.getOrDefault(original.getId(), List.of())))
                .toList();
    }

    /** 원본 수량·금액을 보존하고, 연결된 변동으로 유효 수량·금액을 계산한다. */
    private static StockDeductionResponse.Sale toSale(StockMovement original, List<StockMovement> revisions) {
        // 최초 판매는 재고에 음수 증감량으로 저장되므로 판매 수량으로 반환할 때 부호를 바꾼다.
        long quantity = Math.negateExact(original.getQuantityDelta());
        long amount = original.getSalesAmountDelta();
        long effectiveQuantity = quantity;
        long effectiveAmount = amount;
        boolean cancelled = false;

        for (StockMovement revision : revisions) {
            // 재고가 2개 되돌아오면 유효 판매량은 2개 줄어든다.
            effectiveQuantity = Math.subtractExact(effectiveQuantity, revision.getQuantityDelta());
            // 매출 증감액은 실제 매출의 증감 방향으로 저장되므로 그대로 더한다.
            effectiveAmount = Math.addExact(effectiveAmount, revision.getSalesAmountDelta());
            cancelled |= revision.getMovementType() == MovementType.CANCELLATION;
        }

        return new StockDeductionResponse.Sale(original.getId(),
                original.getOccurredAt().atOffset(ZoneOffset.UTC),
                original.getStockBalance().getItem().getId(),
                quantity, amount, effectiveQuantity, effectiveAmount, cancelled);
    }

    /** 점포·작업자·API별로 요청 키를 구분하며 키 없는 기존 호출도 허용한다. */
    private static Key attemptKey(AccountPrincipal principal, long storeId,
                                  String apiType, String requestKey) {
        return requestKey == null ? null
                : new Key(storeId, principal.role().name(), principal.accountId(), apiType, requestKey);
    }
}