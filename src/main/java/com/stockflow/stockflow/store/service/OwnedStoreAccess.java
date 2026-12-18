package com.stockflow.stockflow.store.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.repository.StoreRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 점주 전용 기능에서 역할과 소유 점포 범위를 확인한다. */
@Service
@RequiredArgsConstructor
public class OwnedStoreAccess {
    private final StoreRepository stores;

    /** 점주 역할을 확인하고 소유 범위 검색에 사용할 계정 ID를 반환한다. */
    public long requireOwner(AccountPrincipal principal) {
        if (principal.role() != AccountRole.OWNER) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        return principal.accountId();
    }

    /** 호출자의 트랜잭션에서 점주가 소유한 점포를 조회한다. */
    public Store requireStore(AccountPrincipal principal, long storeId) {
        return stores.findByIdAndOwnerId(storeId, requireOwner(principal))
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }

    /** 호출자의 쓰기 트랜잭션에서 점주가 소유한 점포만 잠근다. */
    public Store lockStore(AccountPrincipal principal, long storeId) {
        return stores.findLockedByIdAndOwnerId(storeId, requireOwner(principal))
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }
}
