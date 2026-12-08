package com.stockflow.stockflow.store.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.repository.OwnerRepository;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.billing.service.EntitlementService;
import com.stockflow.stockflow.store.dto.StoreRequest;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.repository.StoreRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 점포 생성에 필요한 소유권과 이용권 규칙을 적용한다. */
@RequiredArgsConstructor
@Service
public class StoreService {

    private final StoreRepository storeRepository;
    private final OwnerRepository ownerRepository;
    private final EntitlementService entitlementService;
    private final Clock clock;

    /** 첫 이용권 획득 전이거나 활성 이용권이 있는 점주의 점포를 저장한다. */
    @Transactional
    public Store create(AccountPrincipal principal, StoreRequest request) {
        requireOwner(principal);
        assertStoreSetupAllowed(principal.accountId());
        Owner owner = ownerRepository.findById(principal.accountId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        Store store = Store.create(owner, request.name(), request.areaCode(), request.salesBand(), request.sizeBand());
        return storeRepository.save(store);
    }

    /** 점주의 점포만 최신순 페이지로 조회한다. */
    @Transactional(readOnly = true)
    public Page<Store> list(AccountPrincipal principal, int page, int size) {
        requireOwner(principal);
        return storeRepository.findAllByOwnerIdOrderByCreatedAtDescIdDesc(principal.accountId(), PageRequest.of(page, size));
    }

    /** 점주의 소유 범위에 속한 점포 기본 정보를 조회한다. */
    @Transactional(readOnly = true)
    public Store get(AccountPrincipal principal, long storeId) {
        requireOwner(principal);
        return storeRepository.findByIdAndOwnerId(storeId, principal.accountId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }

    /** 점주의 소유 점포를 확인한 뒤 기본 정보와 상권 분류를 갱신한다. */
    @Transactional
    public Store update(AccountPrincipal principal, long storeId, StoreRequest request) {
        Store store = lockOwnedStoreForSetup(principal, storeId);
        store.updateBasicInfo(request.name(), request.areaCode(), request.salesBand(), request.sizeBand());
        return store;
    }

    /** 첫 결제 전이거나 유효 이용권이 있는 소유 점주의 재고 알림 설정을 저장한다. */
    @Transactional
    public Store updateStockAlerts(AccountPrincipal principal, long storeId,
                                   boolean headerEnabled, boolean emailEnabled, LocalTime dailySendAt) {
        Store store = lockOwnedStoreForSetup(principal, storeId);
        store.updateStockAlerts(headerEnabled, emailEnabled, dailySendAt);
        return store;
    }

    /** 점포 설정 쓰기를 직렬화하고 기존 소유권·이용권 정책을 적용한다. */
    private Store lockOwnedStoreForSetup(AccountPrincipal principal, long storeId) {
        requireOwner(principal);

        // 역할을 확인한 후 소유 점포 행만 잠근다. 타 점포 ID는 404로 처리한다.
        Store store = storeRepository.findLockedByIdAndOwnerId(storeId, principal.accountId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        assertStoreSetupAllowed(principal.accountId());
        return store;
    }

    private static void requireOwner(AccountPrincipal principal) {
        if (principal.role() != AccountRole.OWNER) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
    }

    private void assertStoreSetupAllowed(long ownerId) {
        LocalDateTime now = LocalDateTime.now(clock);
        boolean hasHistory = entitlementService.hasEntitlementHistory(ownerId);
        boolean hasCurrentEntitlement =
                entitlementService.hasActiveUnrefundedEntitlement(ownerId, now);

        if (!hasHistory || hasCurrentEntitlement) {
            return;
        }
        throw new BusinessException(ErrorCode.ENTITLEMENT_REQUIRED);
    }
}
