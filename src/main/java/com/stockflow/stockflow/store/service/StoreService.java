package com.stockflow.stockflow.store.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.repository.OwnerRepository;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.billing.repository.EntitlementRepository;
import com.stockflow.stockflow.store.dto.StoreRequest;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.repository.StoreRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 점포 생성에 필요한 소유권과 이용권 규칙을 적용한다. */
@Service
public class StoreService {

    private final StoreRepository stores;
    private final OwnerRepository owners;
    private final EntitlementRepository entitlements;
    private final Clock clock;

    public StoreService(StoreRepository stores, OwnerRepository owners,
            EntitlementRepository entitlements, Clock clock) {
        this.stores = stores;
        this.owners = owners;
        this.entitlements = entitlements;
        this.clock = clock;
    }

    /** 첫 이용권 획득 전이거나 활성 이용권이 있는 점주의 점포를 저장한다. */
    @Transactional
    public Store create(AccountPrincipal principal, StoreRequest request) {
        requireOwner(principal);
        assertStoreSetupAllowed(principal.accountId());
        Owner owner = owners.findById(principal.accountId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        Store store = Store.create(owner, request.name(), request.areaCode(), request.salesBand(), request.sizeBand());
        return stores.save(store);
    }

    /** 점주의 점포만 최신순 페이지로 조회한다. */
    @Transactional(readOnly = true)
    public Page<Store> list(AccountPrincipal principal, int page, int size) {
        requireOwner(principal);
        return stores.findAllByOwnerIdOrderByCreatedAtDescIdDesc(principal.accountId(), PageRequest.of(page, size));
    }

    /** 점주의 소유 범위에 속한 점포 기본 정보를 조회한다. */
    @Transactional(readOnly = true)
    public Store get(AccountPrincipal principal, long storeId) {
        requireOwner(principal);
        return stores.findByIdAndOwnerId(storeId, principal.accountId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }

    /** 점주의 소유 점포를 확인한 뒤 기본 정보와 상권 분류를 갱신한다. */
    @Transactional
    public Store update(AccountPrincipal principal, long storeId, StoreRequest request) {
        requireOwner(principal);
        Store store = stores.findByIdAndOwnerId(storeId, principal.accountId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        assertStoreSetupAllowed(principal.accountId());
        store.updateBasicInfo(request.name(), request.areaCode(), request.salesBand(), request.sizeBand());
        return store;
    }

    private static void requireOwner(AccountPrincipal principal) {
        if (principal.role() != AccountRole.OWNER) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
    }

    private void assertStoreSetupAllowed(long ownerId) {
        LocalDateTime now = LocalDateTime.now(clock);
        if (!entitlements.existsByOwnerId(ownerId)
                || entitlements.existsByOwnerIdAndStartsAtLessThanEqualAndExpiresAtAfter(ownerId, now, now)) {
            return;
        }
        throw new BusinessException(ErrorCode.ENTITLEMENT_REQUIRED);
    }
}
