package com.stockflow.stockflow.account.service;

import com.stockflow.stockflow.billing.service.EntitlementAccessService;
import org.springframework.stereotype.Service;

/** 점원 관리 경계에 공통 이용권 검사를 연결한다. */
@Service
public class StaffEntitlementAccessAdapter implements StaffEntitlementAccess {

    private final EntitlementAccessService entitlements;

    public StaffEntitlementAccessAdapter(EntitlementAccessService entitlements) {
        this.entitlements = entitlements;
    }

    @Override
    public void requireActive(long ownerId) {
        entitlements.requireActiveEntitlement(ownerId);
    }
}
