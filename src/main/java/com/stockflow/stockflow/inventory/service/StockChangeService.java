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

    /** 권한을 확인한 업무 서비스에서 호출하며, 결과의 변동 행이 새 현재고 버전을 가진다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public StockMovement apply(AccountPrincipal principal, long storeId, long itemId,
                               MovementType type, long delta, Instant occurredAt, StockMovement.Source source) {
        Item item = items.findLockedByStore_IdAndId(storeId, itemId)
                .filter(candidate -> candidate.getDeletedAt() == null)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        StockBalance balance = balances.findLockedByStore_IdAndItem_Id(storeId, item.getId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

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