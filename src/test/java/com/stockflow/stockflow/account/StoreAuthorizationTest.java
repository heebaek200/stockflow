package com.stockflow.stockflow.account;


import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.repository.StaffAssignmentRepository;
import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.account.service.*;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.repository.StoreRepository;
import java.util.Optional;
import org.springframework.dao.DataAccessResourceFailureException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

/** 이용권 미연동·장애를 허용으로 바꾸지 않는 공통 인가 경계를 검증한다. */
class StoreAuthorizationTest {
    private final StoreRepository stores = mock(StoreRepository.class);
    private final StaticListableBeanFactory beans = new StaticListableBeanFactory();
    private final AccountPrincipal owner = new AccountPrincipal(1, AccountRole.OWNER, "test-session");

    @Test void missingEntitlementIntegrationRejectsOperationsButPreservesOwnerReads() {
        StoreAuthorization access = authorization();
        assertThat(access.require(owner, 2, StoreAuthorization.Permission.STORE_READ))
                .isEqualTo(new StoreAuthorization.Scope(2, 1));
        assertThatThrownBy(() -> access.require(owner, 2, StoreAuthorization.Permission.STORE_WRITE))
                .isInstanceOfSatisfying(BusinessException.class, error -> assertThat(error.code()).isEqualTo(ErrorCode.INTERNAL_ERROR));
    }

    @Test void entitlementFailurePropagatesAndNeverReturnsAnAuthorizedScope() {
        DataAccessResourceFailureException unavailable = new org.springframework.dao.DataAccessResourceFailureException("검증용 조회 장애");
        beans.addBean("entitlement", (StaffEntitlementAccess) id -> { throw unavailable; });
        StoreAuthorization access = authorization();
        assertThatThrownBy(() -> access.require(owner, 2, StoreAuthorization.Permission.STORE_WRITE)).isSameAs(unavailable);
    }

    @Test void databaseFailurePropagatesBeforeAnyAccessIsGranted() {
        StoreAuthorization access = authorization();
        DataAccessResourceFailureException unavailable = new org.springframework.dao.DataAccessResourceFailureException("검증용 DB 장애");
        when(stores.findById(2L)).thenThrow(unavailable);
        assertThatThrownBy(() -> access.require(owner, 2, StoreAuthorization.Permission.STORE_READ)).isSameAs(unavailable);
    }

    private StoreAuthorization authorization() {
        Store store = mock(Store.class); Owner account = mock(Owner.class);
        when(account.getId()).thenReturn(1L);
        when(store.getOwner()).thenReturn(account);
        when(stores.findById(2L)).thenReturn(Optional.of(store));
        return new StoreAuthorization(stores, mock(StaffAssignmentRepository.class), beans.getBeanProvider(StaffEntitlementAccess.class));
    }
}
