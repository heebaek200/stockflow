package com.stockflow.stockflow.account.dto;

import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.billing.enums.EntitlementState;
import java.util.List;

/** 현재 계정의 기본 정보와 점주 또는 점원 정보를 담는 응답이다. */
public record CurrentAccount(long accountId, AccountRole role, String displayName, boolean entitlementActive,
                             OwnerContext ownerContext, StaffContext staffContext) {

    /** 점주의 첫 설정, 활성 점포, 이용권 상태와 비밀번호 변경 가능 여부를 담는다. */
    public record OwnerContext(boolean onboardingComplete, List<Long> activeStoreIds,
                               EntitlementState entitlementState, boolean canChangePassword) {}

    /** 점원의 최신 점포 배정과 대시보드 조회·실입고 정정 권한을 담는다. */
    public record StaffContext(long storeId, String storeName, boolean canViewDashboard, boolean canCorrectReceipt) {}
}
