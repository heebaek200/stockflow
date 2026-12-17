package com.stockflow.stockflow.billing.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.billing.dto.CurrentEntitlementResponse;
import com.stockflow.stockflow.billing.dto.PaymentPrepareRequest;
import com.stockflow.stockflow.billing.dto.PaymentPrepareResponse;
import com.stockflow.stockflow.billing.dto.RefundResponse;
import com.stockflow.stockflow.billing.enums.EntitlementState;
import com.stockflow.stockflow.billing.enums.PaymentProvider;
import com.stockflow.stockflow.billing.enums.PaymentStatus;
import com.stockflow.stockflow.billing.enums.RefundStatus;
import com.stockflow.stockflow.billing.service.EntitlementService;
import com.stockflow.stockflow.billing.service.PaymentApprovalPersistenceException;
import com.stockflow.stockflow.billing.service.PaymentService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class BillingControllerAuthorizationTest {

    private final PaymentService payments = mock(PaymentService.class);
    private final PaymentController controller = new PaymentController(payments);

    @Test
    void 범위를_넘는_결제_페이지는_서비스_호출_전에_거절한다() {
        AccountPrincipal owner = new AccountPrincipal(7L, AccountRole.OWNER, "owner-session");

        assertThatThrownBy(() -> controller.list(owner, 2_147_483_648L, 20))
                .isInstanceOfSatisfying(InvalidFieldException.class, exception -> {
                    assertThat(exception.error().field()).isEqualTo("page");
                    assertThat(exception.error().code()).isEqualTo(FieldErrorCode.OUT_OF_RANGE);
                });
        verifyNoInteractions(payments);
    }

    @Test
    void 점원은_점주_결제_준비_API를_호출할_수_없다() {
        AccountPrincipal staff = new AccountPrincipal(12L, AccountRole.STAFF, "staff-session");

        assertThatThrownBy(() -> controller.prepare(
                staff,
                "request-key",
                new PaymentPrepareRequest("KAKAOPAY")
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.ACCESS_DENIED);
        verify(payments, never()).prepare(12L, "request-key", com.stockflow.stockflow.billing.enums.PaymentProvider.KAKAOPAY);
    }

    @Test
    void 미인증_요청은_결제_준비_API에서_거절한다() {
        assertThatThrownBy(() -> controller.prepare(
                null,
                "request-key",
                new PaymentPrepareRequest("KAKAOPAY")
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.UNAUTHENTICATED);
        verify(payments, never()).prepare(
                org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any()
        );
    }

    @Test
    void 점주_결제_준비_요청은_결제_서비스에_전달한다() {
        AccountPrincipal owner = new AccountPrincipal(7L, AccountRole.OWNER, "owner-session");
        PaymentPrepareResponse data = new PaymentPrepareResponse(
                42L,
                PaymentProvider.KAKAOPAY,
                9_900L,
                PaymentStatus.PENDING,
                null
        );
        org.mockito.Mockito.when(payments.prepare(7L, "retry-key", PaymentProvider.KAKAOPAY))
                .thenReturn(new PaymentService.Preparation(data, 201));

        ResponseEntity<ApiResponse<PaymentPrepareResponse>> response = controller.prepare(
                owner,
                "retry-key",
                new PaymentPrepareRequest("KAKAOPAY")
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().data().amount()).isEqualTo(9_900L);
        verify(payments).prepare(7L, "retry-key", PaymentProvider.KAKAOPAY);
    }

    @Test
    void 점주_환불_요청은_요청키와_점주를_환불_서비스에_전달한다() {
        AccountPrincipal owner = new AccountPrincipal(7L, AccountRole.OWNER, "owner-session");
        org.mockito.Mockito.when(payments.refund(7L, 42L, "refund-key"))
                .thenReturn(new RefundResponse(55L, 42L, RefundStatus.SUCCEEDED));

        ResponseEntity<ApiResponse<RefundResponse>> response = controller.refund(owner, 42L, "refund-key");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().data().status()).isEqualTo(RefundStatus.SUCCEEDED);
        verify(payments).refund(7L, 42L, "refund-key");
    }

    @Test
    void 점원은_환불_API를_호출할_수_없다() {
        AccountPrincipal staff = new AccountPrincipal(12L, AccountRole.STAFF, "staff-session");

        assertThatThrownBy(() -> controller.refund(staff, 42L, "refund-key"))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.ACCESS_DENIED);
        verify(payments, never()).refund(12L, 42L, "refund-key");
    }

    @Test
    void 점주는_만료된_이용권_상태도_현재_조회_API에서_확인할_수_있다() {
        EntitlementService entitlementService = mock(EntitlementService.class);
        EntitlementController entitlementController = new EntitlementController(entitlementService);
        AccountPrincipal owner = new AccountPrincipal(7L, AccountRole.OWNER, "owner-session");
        org.mockito.Mockito.when(entitlementService.current(7L))
                .thenReturn(new CurrentEntitlementResponse(EntitlementState.INACTIVE, null));

        ResponseEntity<ApiResponse<CurrentEntitlementResponse>> response = entitlementController.current(owner);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().data().state()).isEqualTo(EntitlementState.INACTIVE);
    }

    @Test
    void PG_승인_후_저장_실패는_계약된_500_안내로_변환한다() {
        ResponseEntity<ApiResponse<Void>> response = controller.approvalPersistenceFailure(
                new PaymentApprovalPersistenceException(7L, 42L, new IllegalStateException("internal"))
        );
        ApiResponse<?> body = response.getBody();

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(body).isNotNull();
        assertThat(body.status()).isEqualTo(500);
        assertThat(body.code()).isEqualTo(ErrorCode.INTERNAL_ERROR.name());
        assertThat(body.message()).isEqualTo("문의해주세요.");
        assertThat(body.data()).isNull();
        assertThat(body.errors()).isEqualTo(List.of());
    }
}
