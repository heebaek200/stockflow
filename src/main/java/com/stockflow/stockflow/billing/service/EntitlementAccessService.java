package com.stockflow.stockflow.billing.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.billing.enums.EntitlementState;
import java.time.LocalDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 다른 기능에서 재사용할 이용권 상태 및 접근 판정을 제공 */
@Service
public class EntitlementAccessService {

    private final EntitlementService entitlements;

    public EntitlementAccessService(EntitlementService entitlements) {
        this.entitlements = entitlements;
    }

    /** 점주의 이용권 상태를 반환 */
    @Transactional(readOnly = true)
    public EntitlementState state(long ownerId) {
        return entitlements.state(ownerId);
    }

    /** 점주에게 활성 이용권이 있는지 확인 */
    @Transactional(readOnly = true)
    public boolean hasActiveEntitlement(long ownerId) {
        return state(ownerId) == EntitlementState.ACTIVE;
    }

    /** 유효한 이용권이 필요한 기능에서 공통으로 호출 */
    @Transactional(readOnly = true)
    public void requireActiveEntitlement(long ownerId) {
        requireAllowed(hasActiveEntitlement(ownerId));
    }

    /** 업무 트랜잭션에서 잠금 뒤에 정한 UTC 시각을 기준으로 활성 이용권을 확인한다. */
    @Transactional(readOnly = true)
    public void requireActiveEntitlement(long ownerId, LocalDateTime nowUtc) {
        requireAllowed(entitlements.hasActiveUnrefundedEntitlement(ownerId, nowUtc));
    }

    /** 첫 결제 전 설정 또는 활성 이용권이 있는 점주의 설정 접근 여부를 반환 */
    @Transactional(readOnly = true)
    public boolean canAccessInitialSetup(long ownerId) {
        return state(ownerId) != EntitlementState.INACTIVE;
    }

    /** 첫 결제 전 점주와 활성 이용권 점주는 허용하고 만료 점주는 거절 */
    @Transactional(readOnly = true)
    public void requireInitialSetupAccess(long ownerId) {
        requireAllowed(canAccessInitialSetup(ownerId));
    }

    /** 품목 잠금 전에 만들어진 업무 트랜잭션의 스냅샷과 분리해 현재 이용권을 확인한다. */
    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public void requireCurrentInitialSetupAccess(long ownerId) {
        requireInitialSetupAccess(ownerId);
    }

    private static void requireAllowed(boolean allowed) {
        if (!allowed) {
            throw new BusinessException(ErrorCode.ENTITLEMENT_REQUIRED);
        }
    }
}
