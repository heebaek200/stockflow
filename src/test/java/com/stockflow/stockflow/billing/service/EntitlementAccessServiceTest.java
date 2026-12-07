package com.stockflow.stockflow.billing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.billing.enums.EntitlementState;
import org.junit.jupiter.api.Test;

class EntitlementAccessServiceTest {

    private final EntitlementService entitlements = mock(EntitlementService.class);
    private final EntitlementAccessService access = new EntitlementAccessService(entitlements);

    @Test
    void 활성_이용권이_있으면_이용권_필요_기능에_접근할_수_있다() {
        when(entitlements.state(1L)).thenReturn(EntitlementState.ACTIVE);

        access.requireActiveEntitlement(1L);

        assertThat(access.hasActiveEntitlement(1L)).isTrue();
    }

    @Test
    void 이용권을_구매한_적_없으면_유료_기능은_거절하고_첫_설정은_허용한다() {
        when(entitlements.state(1L)).thenReturn(EntitlementState.NOT_PURCHASED);

        assertThatThrownBy(() -> access.requireActiveEntitlement(1L))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.ENTITLEMENT_REQUIRED);
        assertThat(access.canAccessInitialSetup(1L)).isTrue();
    }

    @Test
    void 만료된_점주는_첫_설정에_접근할_수_없다() {
        when(entitlements.state(1L)).thenReturn(EntitlementState.INACTIVE);

        assertThat(access.canAccessInitialSetup(1L)).isFalse();
        assertThatThrownBy(() -> access.requireActiveEntitlement(1L))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.ENTITLEMENT_REQUIRED);
    }
}
