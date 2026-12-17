package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 추천 이력과 실제 발주 추세의 공통 조회 권한을 검사한다.
 * 이용권이 만료된 점주도 기존 기록은 조회할 수 있다.
 */
@Component
@RequiredArgsConstructor
class RecommendationReadAccess {

    private final StoreAuthorization authorization;

    /** 점주 역할과 점포 소유권을 확인하고 검증된 점주 ID를 반환한다. */
    long requireOwner(AccountPrincipal principal, long storeId) {

        // 점원은 별도의 대시보드 권한이 있어도 조회할 수 없다.
        if (principal.role() != AccountRole.OWNER) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        // 기존 공통 권한 모듈에서 점포 소유권을 확인한다.
        // 조회 권한만 요청하므로 이용권 만료 후에도 접근할 수 있다.
        return authorization.require(
                principal,
                storeId,
                StoreAuthorization.Permission.STORE_READ
        ).ownerId();
    }
}