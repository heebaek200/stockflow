package com.stockflow.stockflow.inventory.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.entity.StaffAssignment;
import com.stockflow.stockflow.account.repository.StaffAssignmentRepository;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.billing.service.EntitlementService;
import com.stockflow.stockflow.inventory.dto.InventoryRequest.ItemValues;
import com.stockflow.stockflow.inventory.dto.InventoryResponse;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.inventory.entity.StockMovement;
import com.stockflow.stockflow.inventory.enums.MovementType;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.inventory.repository.StockBalanceRepository;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.entity.StoreOnboardingStep;
import com.stockflow.stockflow.store.enums.OnboardingStepCode;
import com.stockflow.stockflow.store.repository.StoreOnboardingStepRepository;
import com.stockflow.stockflow.store.repository.StoreRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InventoryService {
    private static final String ACTIVE_NAME_CONSTRAINT = "uq_item_store_active_name";

    private final ItemRepository items;
    private final StockBalanceRepository balances;
    private final StockMovementRepository movements;
    private final StoreRepository stores;
    private final StaffAssignmentRepository assignments;
    private final StoreOnboardingStepRepository steps;
    private final EntitlementService entitlements;
    private final StockChangeService changes;
    private final Clock clock;

    /** 요청 점포의 활성 품목만 조회하고 페이지 적용 전 건수를 돌려준다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public InventoryResponse.ItemPage list(AccountPrincipal principal, long storeId, int page, int size) {
        requireReadAccess(principal, storeId);
        long total = items.countByStore_IdAndDeletedAtIsNull(storeId);

        // 결과 범위 밖의 유효한 페이지는 목록 쿼리 없이 전체 건수를 유지해 반환한다.
        if (total == 0 || page > (total - 1) / size) {
            return new InventoryResponse.ItemPage(List.of(), page, size, total);
        }
        List<InventoryResponse.ItemView> result = items
                .findByStore_IdAndDeletedAtIsNullOrderByIdDesc(storeId, PageRequest.of(page, size)).stream()
                .map(InventoryResponse.ItemView::from).toList();
        return new InventoryResponse.ItemPage(result, page, size, total);
    }

    /** 품목과 수량 0의 현재고를 함께 만들고 첫 품목 등록 단계를 완료한다. */
    @Transactional
    public InventoryResponse.ItemView create(AccountPrincipal principal, long storeId, ItemValues values) {
        Store store = ownedStoreForSetup(principal, storeId);
        Item item = Item.create(store, values.name(), values.baseUnit(), values.itemKind(),
                values.price(), values.shortage(), values.overstock());
        try {
            // DB 고유 제약이 동시 등록도 거절하도록 여기서 INSERT를 실행한다.
            items.saveAndFlush(item);
        } catch (DataIntegrityViolationException error) {
            throw translateItemConstraint(error);
        }
        balances.save(StockBalance.open(item));
        completeStep(store, OnboardingStepCode.ITEM_SETUP);
        return InventoryResponse.ItemView.from(item);
    }

    /** 소유 범위에 있는 활성 품목의 기본 정보와 경고 기준을 조회한다. */
    @Transactional(readOnly = true)
    public InventoryResponse.ItemView get(AccountPrincipal principal, long storeId, long itemId) {
        requireReadAccess(principal, storeId);
        Item item = items.findByStore_IdAndIdAndDeletedAtIsNull(storeId, itemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        return InventoryResponse.ItemView.from(item);
    }

    /** 재고 이력이 있으면 단위 변경만 잠그고 다른 품목 정보는 수정할 수 있게 한다. */
    @Transactional
    public InventoryResponse.ItemView update(AccountPrincipal principal, long storeId, long itemId, ItemValues values) {
        Store store = ownedStore(principal, storeId);
        requireSetupEntitlement(store.getOwner().getId());
        Item item = lockActiveItem(storeId, itemId);

        if (item.getBaseUnit() != values.baseUnit()) {
            // 재고 변경 서비스와 같은 품목 → 현재고 순서로 잠근다.
            StockBalance balance = balances.findLockedByStore_IdAndItem_Id(storeId, itemId)
                    .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
            if (balance.getVersion() > 0
                    || movements.findFirstByStockBalance_IdOrderByBalanceVersionDesc(balance.getId()).isPresent()) {
                throw new BusinessException(ErrorCode.ITEM_UNIT_LOCKED);
            }
        }
        item.updateDetails(values.name(), values.baseUnit(), values.itemKind(),
                values.price(), values.shortage(), values.overstock());
        try {
            items.flush();
        } catch (DataIntegrityViolationException error) {
            throw translateItemConstraint(error);
        }
        return InventoryResponse.ItemView.from(item);
    }

    /** 품목을 활성 목록에서 제외하고 기존 재고 행과 변동은 보존한다. */
    @Transactional
    public void delete(AccountPrincipal principal, long storeId, long itemId) {
        Store store = ownedStore(principal, storeId);
        requireActiveEntitlement(store.getOwner().getId());
        lockActiveItem(storeId, itemId).markDeleted(nowUtc());
    }

    /** 요청 점포에 속한 품목의 현재고와 버전을 조회한다. */
    @Transactional(readOnly = true)
    public InventoryResponse.Stock stock(AccountPrincipal principal, long storeId, long itemId) {
        requireReadAccess(principal, storeId);
        return InventoryResponse.Stock.from(findBalance(storeId, itemId));
    }

    /** 조회한 현재고 버전까지의 변동만 버전 오름차순으로 반환한다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public InventoryResponse.Movements movements(
            AccountPrincipal principal, long storeId, long itemId, long afterVersion) {
        requireReadAccess(principal, storeId);
        StockBalance balance = findBalance(storeId, itemId);
        long currentVersion = balance.getVersion();
        if (afterVersion > currentVersion) {
            throw new InvalidFieldException("afterVersion", FieldErrorCode.OUT_OF_RANGE,
                    "현재 재고 버전 이하를 입력해 주세요.");
        }

        List<InventoryResponse.Movement> result = movements
                .findByStockBalance_IdAndBalanceVersionGreaterThanAndBalanceVersionLessThanEqualOrderByBalanceVersionAsc(
                        balance.getId(), afterVersion, currentVersion)
                .stream().map(InventoryResponse.Movement::from).toList();
        return new InventoryResponse.Movements(InventoryResponse.Stock.from(balance), result);
    }

    /** 수량이 0이어도 초기 변동을 기록하고 체크리스트를 같은 트랜잭션에서 갱신한다. */
    @Transactional
    public InventoryResponse.InitialStock initialStock(
            AccountPrincipal principal, long storeId, long itemId, long quantity) {
        Store store = ownedStoreForSetup(principal, storeId);
        StockMovement movement = changes.apply(principal, storeId, itemId,
                MovementType.INITIAL_STOCK, quantity, clock.instant(), StockMovement.Source.none());
        completeStep(store, OnboardingStepCode.INITIAL_STOCK);
        return new InventoryResponse.InitialStock(movement.getId(),
                InventoryResponse.Stock.from(movement.getStockBalance()));
    }

    /** 등록과 초기 재고는 점포를 먼저 잠가 체크리스트 중복 생성을 막는다. */
    private Store ownedStoreForSetup(AccountPrincipal principal, long storeId) {
        requireOwner(principal);
        Store store = stores.findLockedByIdAndOwnerId(storeId, principal.accountId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        requireSetupEntitlement(store.getOwner().getId());
        return store;
    }

    /** 소유 점주만 쓰기 작업에 접근할 수 있다. */
    private Store ownedStore(AccountPrincipal principal, long storeId) {
        requireOwner(principal);
        return stores.findByIdAndOwnerId(storeId, principal.accountId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }

    /** 점주는 자기 점포를, 점원은 활성 이용권이 있는 배정 점포를 조회한다. */
    private void requireReadAccess(AccountPrincipal principal, long storeId) {
        if (principal.role() == AccountRole.OWNER) {
            ownedStore(principal, storeId);
            return;
        }
        StaffAssignment assignment = assignments.findByStaff_IdAndStore_IdAndDeletedAtIsNullAndStaff_DeletedAtIsNull(
                        principal.accountId(), storeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        long ownerId = assignment.getStore().getOwner().getId();
        if (assignment.getStaff().getOwner().getId() != ownerId) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }
        if (!entitlements.hasActiveUnrefundedEntitlement(ownerId, nowUtc())) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
    }

    /** 첫 이용권 전에는 설정을 허용하고, 이후에는 유효한 이용권을 요구한다. */
    private void requireSetupEntitlement(long ownerId) {
        if (entitlements.hasEntitlementHistory(ownerId)) {
            requireActiveEntitlement(ownerId);
        }
    }

    /** 활성 이용권이 필요한 쓰기 작업의 접근 조건을 확인한다. */
    private void requireActiveEntitlement(long ownerId) {
        if (!entitlements.hasActiveUnrefundedEntitlement(ownerId, nowUtc())) {
            throw new BusinessException(ErrorCode.ENTITLEMENT_REQUIRED);
        }
    }

    /** 점주 전용 API에 점원이 접근하면 공통 권한 오류를 반환한다. */
    private static void requireOwner(AccountPrincipal principal) {
        if (principal.role() != AccountRole.OWNER) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
    }

    /** 수정·삭제는 재고 변경과 같은 품목 행을 잠근 뒤 활성 여부를 확인한다. */
    private Item lockActiveItem(long storeId, long itemId) {
        return items.findLockedByStore_IdAndId(storeId, itemId)
                .filter(item -> item.getDeletedAt() == null)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }

    /** 과거 변동 조회를 위해 논리 삭제된 품목의 현재고 참조도 유지한다. */
    private StockBalance findBalance(long storeId, long itemId) {
        return balances.findByStore_IdAndItem_Id(storeId, itemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }

    /** 점포 잠금 아래에서 최초 완료 시각을 한 번만 기록한다. */
    private void completeStep(Store store, OnboardingStepCode code) {
        StoreOnboardingStep step = steps.findByStore_IdAndStepCode(store.getId(), code)
                .orElseGet(() -> StoreOnboardingStep.start(store, code));
        step.completeOnce(nowUtc());
        steps.save(step);
    }

    /** 활성 이름 고유 제약 위반만 품목명 중복으로 처리한다. */
    private static RuntimeException translateItemConstraint(DataIntegrityViolationException error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                String name = violation.getConstraintName();
                if (ACTIVE_NAME_CONSTRAINT.equals(name)
                        || (name != null && name.endsWith("." + ACTIVE_NAME_CONSTRAINT))) {
                    return new BusinessException(ErrorCode.CONFLICT);
                }
            }
        }
        return error;
    }

    /** DB의 수정·완료 시각 형식에 맞춰 현재 UTC 시각을 구한다. */
    private LocalDateTime nowUtc() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
