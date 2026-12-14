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
import com.stockflow.stockflow.inventory.repository.StocktakeRepository;
import com.stockflow.stockflow.notification.enums.NotificationType;
import com.stockflow.stockflow.notification.service.NotificationCreationService;
import com.stockflow.stockflow.store.entity.Store;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.function.Function;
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
    private final StocktakeRepository stocktakes;
    private final NotificationCreationService notificationCreation;
    private final EntityManager entityManager;
    private final Clock clock;

    /**
     * 호출 업무의 트랜잭션에서 현재고를 변경하고 저장된 변동 이력을 반환한다.
     *
     * 호출자는 점포·품목 권한과 업무 입력을 먼저 검증하고, 변동 유형에 필요한 원본 정보를
     * Source에 담는다. 수량 증가는 양수, 차감은 음수로 전달한다.
     * 여러 품목을 변경할 때는 품목 ID 오름차순으로 호출하고, 사전 조회한 현재고를 직접 변경하지 않는다.
     * 실사와 정정·취소는 각각의 전용 메서드로 호출한다.
     *
     * @throws BusinessException 대상이 없거나, 이미 초기화됐거나, 변경 후 재고가 음수인 경우
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public StockMovement apply(AccountPrincipal principal, long storeId, long itemId,
                               MovementType type, long delta, Instant occurredAt,
                               StockMovement.Source source) {
        if (type == MovementType.STOCKTAKE_ADJUSTMENT
                || type == MovementType.CORRECTION || type == MovementType.CANCELLATION) {
            throw new IllegalArgumentException("실사와 정정·취소는 전용 메서드로 호출해야 합니다.");
        }

        StockBalance balance = lockBalance(storeId, itemId, false);
        if (type == MovementType.INITIAL_STOCK) {
            if (delta < 0) {
                throw new InvalidFieldException("quantity", FieldErrorCode.OUT_OF_RANGE,
                        "초기 수량은 0 이상이어야 합니다.");
            }

            // 초기 수량을 0으로 기록했더라도 변동 이력이 있으면 이미 초기화된 상태다.
            if (balance.getVersion() > 0
                    || movements.findFirstByStockBalance_IdOrderByBalanceVersionDesc(balance.getId()).isPresent()) {
                throw new BusinessException(ErrorCode.INITIAL_STOCK_ALREADY_STARTED);
            }
        }

        return persistMovement(balance, type, delta, occurredAt, resolveActor(principal), source);
    }

    /**
     * 호출 업무의 트랜잭션에서 품목과 현재고를 잠그고 실사 시작 버전을 검증한다.
     *
     * 호출자는 권한과 업무 입력을 먼저 검증하고 시작 버전과 실물 수량을 전달한다.
     * 검증에 성공하면 실사 기록과 현재고, 변동 이력을 같은 트랜잭션에서 저장한다.
     *
     * @throws BusinessException 실사 시작 이후 현재고 버전이 바뀌었으면 STOCKTAKE_STALE
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public StockMovement applyStocktake(AccountPrincipal principal, long storeId, long itemId,
                                        long expectedVersion, long countedQuantity, Instant countedAt) {
        StockBalance balance = lockBalance(storeId, itemId, false);

        // 실사 기록을 저장하기 전에 현재고 잠금과 시작 버전 검증을 끝낸다.
        if (balance.getVersion() != expectedVersion) {
            throw new BusinessException(ErrorCode.STOCKTAKE_STALE);
        }
        if (countedQuantity < 0) {
            throw new InvalidFieldException("countedQuantity", FieldErrorCode.OUT_OF_RANGE,
                    "실사 수량은 0 이상이어야 합니다.");
        }

        // 실물 수량과 잠금 이후에 읽은 현재고의 차이를 반영한다.
        long delta = countedQuantity - balance.getQuantity();
        Actor actor = resolveActor(principal);
        Stocktake stocktake = stocktakes.save(Stocktake.record(balance, countedQuantity, expectedVersion,
                LocalDateTime.ofInstant(countedAt, ZoneOffset.UTC), actor.type(), actor.owner(), actor.staff()));

        StockMovement.Source source = new StockMovement.Source(null, stocktake, null, null, null, null);
        return persistMovement(balance, MovementType.STOCKTAKE_ADJUSTMENT, delta, countedAt, actor, source);
    }

    /**
     * 호출 업무의 트랜잭션에서 유효한 입고·판매 원본을 정정하거나 취소한다.
     *
     * 호출자는 권한과 업무 입력을 먼저 검증한다. 원본이 유효하면 삭제된 품목도 처리하며
     * 품목의 삭제 상태는 유지한다.
     * 계산 함수는 품목과 현재고가 잠긴 상태에서 같은 트랜잭션으로 실행한다.
     * 함수 안에서 직전 유효 수량과 매출을 최신 잠금 조회로 읽고 증감량을 계산한다.
     * 잠금 전에 조회한 값이나 미리 계산한 증감량은 사용하지 않는다.
     *
     * @throws BusinessException 원본을 찾을 수 없거나, 이미 취소됐거나, 변경 후 재고가 음수인 경우
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public StockMovement applyRevision(AccountPrincipal principal, long storeId, long itemId,
                                       MovementType type, long originalId, String reason,
                                       Instant occurredAt, Function<StockMovement, RevisionDelta> calculate) {
        if (type != MovementType.CORRECTION && type != MovementType.CANCELLATION) {
            throw new IllegalArgumentException("정정 또는 취소 유형을 전달해야 합니다.");
        }

        StockBalance balance = lockBalance(storeId, itemId, true);
        StockMovement original = requireRevisionOriginal(balance, originalId, reason);

        // 잠금과 원본 검증을 끝낸 뒤 직전 유효 수량과 금액을 기준으로 계산한다.
        RevisionDelta delta = calculate.apply(original);
        StockMovement.Source source = new StockMovement.Source(
                null, null, original, reason, null, delta.salesAmountDelta());

        return persistMovement(balance, type, delta.quantityDelta(),
                occurredAt, resolveActor(principal), source);
    }

    /** 현재고와 버전을 갱신하고 같은 트랜잭션에서 변동 이력을 저장한다. */
    private StockMovement persistMovement(StockBalance balance, MovementType type, long delta,
                                          Instant occurredAt, Actor actor, StockMovement.Source source) {
        long before = balance.getQuantity();
        long after = quantityAfter(before, delta);
        long expectedVersion = balance.getVersion();
        LocalDateTime updatedAt = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);

        // 잠금 안에서 확인한 버전을 기준으로 수량을 갱신하고 버전을 1 증가시킨다.
        if (balances.advanceVersion(balance.getId(), expectedVersion, after, updatedAt) != 1) {
            throw new BusinessException(ErrorCode.CONFLICT);
        }

        // JPQL UPDATE로 바뀐 수량과 버전을 다시 읽어 새 버전을 변동 이력에 연결한다.
        entityManager.refresh(balance);

        StockMovement movement = movements.save(StockMovement.record(balance, type, before, delta,
                occurredAt.atZone(BUSINESS_ZONE).toLocalDate(),
                LocalDateTime.ofInstant(occurredAt, ZoneOffset.UTC),
                actor.type(), actor.owner(), actor.staff(), source));

        createStockAlertOnEntry(balance, before, after);
        return movement;
    }

    /** 상태가 새로 부족·과잉이 된 경우에만 현재 트랜잭션에 알림을 추가한다. */
    private void createStockAlertOnEntry(StockBalance balance, long before, long after) {
        Item item = balance.getItem();
        Store store = balance.getStore();
        AlertState previousState = alertState(before, item.getShortageThreshold(), item.getOverstockThreshold());
        AlertState currentState = alertState(after, item.getShortageThreshold(), item.getOverstockThreshold());
        if (currentState == AlertState.NORMAL || currentState == previousState) {
            return;
        }

        boolean headerVisible = Boolean.TRUE.equals(store.getStockHeaderEnabled());
        boolean emailEnabled = Boolean.TRUE.equals(store.getStockEmailEnabled());
        if (!headerVisible && !emailEnabled) {
            return;
        }

        Instant now = clock.instant();
        NotificationType type = currentState == AlertState.SHORTAGE
                ? NotificationType.STOCK_SHORTAGE : NotificationType.STOCK_EXCESS;
        LocalDate businessDate = now.atZone(BUSINESS_ZONE).toLocalDate();
        notificationCreation.createStockAlert(
                store.getOwner().getId(), store.getId(), item.getId(), type, businessDate,
                LocalDateTime.ofInstant(now, ZoneOffset.UTC), headerVisible, emailEnabled);
    }

    /** 품목 기준과 수량으로 현재의 재고 경고 상태를 계산한다. */
    private static AlertState alertState(long quantity, Long shortageThreshold, Long overstockThreshold) {
        if (shortageThreshold != null && quantity < shortageThreshold) {
            return AlertState.SHORTAGE;
        }
        if (overstockThreshold != null && quantity > overstockThreshold) {
            return AlertState.EXCESS;
        }
        return AlertState.NORMAL;
    }

    /** 로그인 계정의 역할에 맞는 작업자 정보를 가져온다. */
    private Actor resolveActor(AccountPrincipal principal) {
        ActorType type = switch (principal.role()) {
            case OWNER -> ActorType.OWNER;
            case STAFF -> ActorType.STAFF;
        };
        Owner owner = type == ActorType.OWNER
                ? entityManager.getReference(Owner.class, principal.accountId()) : null;
        Staff staff = type == ActorType.STAFF
                ? entityManager.getReference(Staff.class, principal.accountId()) : null;
        return new Actor(type, owner, staff);
    }

    /** 잠금 안에서 계산한 수량과 매출의 증감값이다. 입고 정정·취소의 매출 증감액은 null이다. */
    public record RevisionDelta(long quantityDelta, Long salesAmountDelta) {
    }

    /** 실사와 변동 이력에 함께 기록할 작업자 정보다. */
    private record Actor(ActorType type, Owner owner, Staff staff) {
    }

    private enum AlertState {
        NORMAL, SHORTAGE, EXCESS
    }

    /** 같은 현재고에 속하는 입고·판매 원본을 확인하고, 이미 취소된 원본은 거절한다. */
    private StockMovement requireRevisionOriginal(StockBalance balance, long originalId, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new InvalidFieldException("reason", FieldErrorCode.REQUIRED,
                    "정정·취소 사유를 입력해 주세요.");
        }

        // 잠근 현재고에 속하는 입고·판매 원본만 조회한다.
        StockMovement original = movements.findByIdAndStockBalance_IdAndMovementTypeIn(
                        originalId, balance.getId(), List.of(MovementType.RECEIPT, MovementType.SALE))
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        // 이미 취소한 원본은 다시 정정하거나 취소할 수 없다.
        if (movements.findFirstByRevisesMovement_IdAndMovementType(
                original.getId(), MovementType.CANCELLATION).isPresent()) {
            throw new BusinessException(ErrorCode.CONFLICT);
        }

        return original;
    }

    /** 품목과 현재고를 순서대로 잠그고 최신 상태를 반환한다. */
    private StockBalance lockBalance(long storeId, long itemId, boolean allowDeleted) {
        // 품목 행을 잠그면서 사전에 조회한 엔티티 대신 DB의 최신 삭제 상태를 읽는다.
        boolean deleted = items.findLockedDeletionFlag(storeId, itemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND)) == 1;
        if (deleted && !allowDeleted) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }

        StockBalance balance = balances.findByStore_IdAndItem_Id(storeId, itemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        // 이미 조회한 현재고라도 잠금과 함께 수량과 버전을 다시 읽는다.
        entityManager.refresh(balance, LockModeType.PESSIMISTIC_WRITE);
        return balance;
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
