package com.stockflow.stockflow.inventory.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.entity.Staff;
import com.stockflow.stockflow.account.enums.ActorType;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.inventory.entity.StockMovement;
import com.stockflow.stockflow.inventory.entity.Stocktake;
import com.stockflow.stockflow.inventory.enums.MovementType;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.inventory.repository.StockBalanceRepository;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 재고의 수량·버전 변경과 변동 이력 저장을 한 트랜잭션에 묶는다. */
@Service
@RequiredArgsConstructor
public class StockChangeService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final ItemRepository items;
    private final StockBalanceRepository balances;
    private final StockMovementRepository movements;
    private final EntityManager entityManager;
    private final Clock clock;

    /**
     * 호출 업무의 트랜잭션에서 현재고와 버전을 갱신하고 저장된 변동 이력을 반환한다.
     *
     * 호출자는 점포·품목의 접근 권한과 업무별 입력을 먼저 검증한다.
     * 이 메서드는 기존 트랜잭션이 필요하다. 수량 증가는 양수, 차감은 음수의 delta를 전달한다.
     * Source에는 유형에 따라 입고 상세, 실사 기록, 원본 변동과 사유, 매출 정보를 담는다.
     * 실사는 Source의 실사 기록에 있는 시작 버전과 실물 수량으로 차이를 계산한다.
     *
     * 품목과 현재고를 이 순서로 잠그고 최신 상태를 확인한다.
     * 사전 조회는 가능하지만, 갱신 전에 다시 읽으므로 호출자가 대상 엔티티를 직접 변경하면 안 된다.
     * 여러 품목을 변경할 때는 품목 ID 오름차순으로 호출한다.
     * 삭제된 품목은 유효한 기존 입고·판매 정정과 취소에만 허용하며 삭제 상태는 유지한다.
     *
     * @throws BusinessException 대상이나 원본이 없거나 이미 취소된 경우,
     *         초기화가 끝났거나 실사 버전이 다르거나 변경 후 재고가 음수인 경우
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public StockMovement apply(AccountPrincipal principal, long storeId, long itemId,
                               MovementType type, long delta, Instant occurredAt, StockMovement.Source source) {
        // 사전 조회한 엔티티 상태에 의존하지 않고 품목 행을 잠그면서 최신 삭제 여부를 읽는다.
        boolean deleted = items.findLockedDeletionFlag(storeId, itemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND)) == 1;

        // 삭제된 품목의 신규 변경을 막고, 정정·취소는 아래에서 원본과 사유를 검증한다.
        boolean revision = type == MovementType.CORRECTION || type == MovementType.CANCELLATION;
        if (deleted && !revision) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }

        // 요청한 점포와 품목에 속한 현재고 행을 찾는다.
        StockBalance balance = balances.findByStore_IdAndItem_Id(storeId, itemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        // 사전 조회한 값이 남아 있을 수 있으므로, 행을 잠그면서 최신 수량과 버전을 다시 읽는다.
        entityManager.refresh(balance, LockModeType.PESSIMISTIC_WRITE);

        if (revision) {
            // 정정·취소 유형이라도 같은 현재고의 원본인지, 사유가 있는지, 이미 취소됐는지 확인한다.
            validateRevision(balance, source);
        }

        // 빈 재고 행과 초기 수량 0을 기록한 재고 행은 이력 유무로 구분한다.
        if (type == MovementType.INITIAL_STOCK) {
            if (delta < 0) {
                throw new InvalidFieldException("quantity", FieldErrorCode.OUT_OF_RANGE,
                        "초기 수량은 0 이상이어야 합니다.");
            }
            if (balance.getVersion() > 0
                    || movements.findFirstByStockBalance_IdOrderByBalanceVersionDesc(balance.getId()).isPresent()) {
                throw new BusinessException(ErrorCode.INITIAL_STOCK_ALREADY_STARTED);
            }
        }

        if (type == MovementType.STOCKTAKE_ADJUSTMENT) {
            delta = stocktakeDelta(balance, source);
        }

        long before = balance.getQuantity();
        long after = quantityAfter(before, delta);
        long expectedVersion = balance.getVersion();
        LocalDateTime updatedAt = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        if (balances.advanceVersion(balance.getId(), expectedVersion, after, updatedAt) != 1) {
            throw new BusinessException(ErrorCode.CONFLICT);
        }

        // JPQL 일괄 UPDATE가 바꾼 수량과 버전을 영속성 컨텍스트에 다시 읽는다.
        entityManager.refresh(balance);

        ActorType actorType = switch (principal.role()) {
            case OWNER -> ActorType.OWNER;
            case STAFF -> ActorType.STAFF;
        };
        Owner owner = actorType == ActorType.OWNER
                ? entityManager.getReference(Owner.class, principal.accountId()) : null;
        Staff staff = actorType == ActorType.STAFF
                ? entityManager.getReference(Staff.class, principal.accountId()) : null;

        return movements.save(StockMovement.record(balance, type, before, delta,
                occurredAt.atZone(BUSINESS_ZONE).toLocalDate(),
                LocalDateTime.ofInstant(occurredAt, ZoneOffset.UTC),
                actorType, owner, staff, source));
    }

    /** 같은 현재고의 입고·판매 원본인지, 이미 취소됐는지 확인한다. */
    private void validateRevision(StockBalance balance, StockMovement.Source source) {
        StockMovement reference = source.revisesMovement();
        if (reference == null || reference.getId() == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }
        if (source.reason() == null || source.reason().isBlank()) {
            throw new InvalidFieldException("reason", FieldErrorCode.REQUIRED,
                    "정정·취소 사유를 입력해 주세요.");
        }

        StockMovement original = movements.findByIdAndStockBalance_IdAndMovementTypeIn(
                        reference.getId(), balance.getId(), List.of(MovementType.RECEIPT, MovementType.SALE))
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        if (movements.findFirstByRevisesMovement_IdAndMovementType(
                original.getId(), MovementType.CANCELLATION).isPresent()) {
            throw new BusinessException(ErrorCode.CONFLICT);
        }
    }

    /** 잠근 현재고에서 실사 시작 버전을 확인한 뒤 실물 수량과의 차이를 계산한다. */
    private static long stocktakeDelta(StockBalance balance, StockMovement.Source source) {
        Stocktake stocktake = source.stocktake();
        if (stocktake == null || !balance.getId().equals(stocktake.getStockBalance().getId())) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }
        if (!balance.getVersion().equals(stocktake.getExpectedVersion())) {
            throw new BusinessException(ErrorCode.STOCKTAKE_STALE);
        }
        if (stocktake.getCountedQuantity() < 0) {
            throw new InvalidFieldException("countedQuantity", FieldErrorCode.OUT_OF_RANGE,
                    "실사 수량은 0 이상이어야 합니다.");
        }
        return stocktake.getCountedQuantity() - balance.getQuantity();
    }

    /** 출고로 결과가 음수가 되거나 정수 범위를 넘는 변경을 DB 갱신 전에 거절한다. */
    private static long quantityAfter(long before, long delta) {
        long after;
        try {
            after = Math.addExact(before, delta);
        } catch (ArithmeticException overflow) {
            throw new InvalidFieldException("quantity", FieldErrorCode.OUT_OF_RANGE,
                    "변경 후 재고가 저장 가능한 수량 범위를 벗어납니다.");
        }
        if (after < 0) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_STOCK);
        }
        return after;
    }
}