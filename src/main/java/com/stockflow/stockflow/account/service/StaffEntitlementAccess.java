package com.stockflow.stockflow.account.service;

/** #67 공통 이용권 검사를 점원 관리에 연결하는 경계이며 미등록 시 관리 요청은 허용하지 않는다. */
@FunctionalInterface
public interface StaffEntitlementAccess {
    /** 최신 이용권이 없는 점주는 ENTITLEMENT_REQUIRED로 거절하고 조회 장애는 전파한다. */
    void requireActive(long ownerId);
}
