package com.stockflow.stockflow.billing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.billing.client.KakaoPayChannel;
import com.stockflow.stockflow.billing.client.dto.PortOneCancellationResponse;
import com.stockflow.stockflow.billing.client.dto.PortOnePaymentResponse;
import com.stockflow.stockflow.billing.client.TossPayChannel;
import com.stockflow.stockflow.billing.client.PortOnePaymentClient;
import com.stockflow.stockflow.billing.dto.EntitlementResponse;
import com.stockflow.stockflow.billing.dto.PaymentListResponse;
import com.stockflow.stockflow.billing.dto.PaymentPrepareResponse;
import com.stockflow.stockflow.billing.dto.PaymentResponse;
import com.stockflow.stockflow.billing.dto.RefundResponse;
import com.stockflow.stockflow.billing.entity.Entitlement;
import com.stockflow.stockflow.billing.entity.Payment;
import com.stockflow.stockflow.billing.entity.Refund;
import com.stockflow.stockflow.billing.enums.PaymentFailureCode;
import com.stockflow.stockflow.billing.enums.PaymentProvider;
import com.stockflow.stockflow.billing.enums.PaymentStatus;
import com.stockflow.stockflow.billing.enums.RefundStatus;
import com.stockflow.stockflow.billing.repository.EntitlementRepository;
import com.stockflow.stockflow.billing.repository.PaymentRepository;
import com.stockflow.stockflow.billing.repository.RefundRepository;
import com.stockflow.stockflow.billing.service.PaymentTransactions.PreparedPayment;
import com.stockflow.stockflow.billing.service.PaymentTransactions.PreparedRefund;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.client.ResourceAccessException;

class PaymentServiceTest {

    private static final long OWNER_ID = 7L;
    private static final long PAYMENT_ID = 42L;
    private static final Instant NOW = Instant.parse("2026-12-07T12:00:00Z");

    private final PaymentTransactions transactions = mock(PaymentTransactions.class);
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final EntitlementRepository entitlements = mock(EntitlementRepository.class);
    private final RefundRepository refunds = mock(RefundRepository.class);
    private final EntitlementService entitlementService = mock(EntitlementService.class);
    private final PortOnePaymentClient portOne = mock(PortOnePaymentClient.class);
    private final KakaoPayChannel kakaoPay = mock(KakaoPayChannel.class);
    private final TossPayChannel tossPay = mock(TossPayChannel.class);
    private PaymentService service;

    @BeforeEach
    void setUp() {
        when(portOne.storeId()).thenReturn("store-test");
        when(kakaoPay.provider()).thenReturn(PaymentProvider.KAKAOPAY);
        when(kakaoPay.channelKey()).thenReturn("channel-kakao-test");
        when(tossPay.provider()).thenReturn(PaymentProvider.TOSS_PAY);
        when(tossPay.channelKey()).thenReturn("channel-toss-test");
        when(refunds.findTopByPayment_IdAndStatusNotOrderByRequestedAtDescIdDesc(
                anyLong(), eq(RefundStatus.PENDING)))
                .thenReturn(Optional.empty());
        service = new PaymentService(
                transactions,
                payments,
                entitlements,
                refunds,
                entitlementService,
                portOne,
                List.of(kakaoPay, tossPay),
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
    }

    @Test
    void 두_결제사_준비_요청은_서버_금액과_각자_채널을_사용한다() {
        when(transactions.prepare(
                eq(OWNER_ID), any(PaymentProvider.class), anyString(), anyString(), eq(9_900L), any(LocalDateTime.class)
        )).thenAnswer(invocation -> {
            PaymentProvider provider = invocation.getArgument(1);
            return new PreparedPayment(payment(provider, PaymentStatus.PENDING, "order-" + provider), true);
        });

        for (PaymentProvider provider : List.of(PaymentProvider.KAKAOPAY, PaymentProvider.TOSS_PAY)) {
            PaymentService.Preparation result = service.prepare(OWNER_ID, "request-" + provider, provider);
            PaymentPrepareResponse response = result.response();

            assertThat(result.httpStatus()).isEqualTo(201);
            assertThat(response.amount()).isEqualTo(9_900L);
            assertThat(response.provider()).isEqualTo(provider);
            assertThat(response.checkout().paymentId()).isEqualTo("order-" + provider);
            assertThat(response.checkout().totalAmount()).isEqualTo(9_900L);
            assertThat(response.checkout().channelKey()).isEqualTo(
                    provider == PaymentProvider.KAKAOPAY ? "channel-kakao-test" : "channel-toss-test");
        }
    }

    @Test
    void 같은_준비_키의_미확정_결제는_같은_외부_결제_ID로_재시도할_수_있다() {
        Payment pending = payment(PaymentProvider.KAKAOPAY, PaymentStatus.PENDING, "order-existing");
        when(transactions.prepare(
                eq(OWNER_ID), eq(PaymentProvider.KAKAOPAY), eq("same-key"), anyString(), eq(9_900L), any(LocalDateTime.class)
        )).thenReturn(new PreparedPayment(pending, false));
        when(portOne.getPayment("order-existing")).thenReturn(Optional.empty());

        PaymentService.Preparation result = service.prepare(OWNER_ID, "same-key", PaymentProvider.KAKAOPAY);

        assertThat(result.httpStatus()).isEqualTo(200);
        assertThat(result.response().checkout().paymentId()).isEqualTo("order-existing");
        assertThat(result.response().status()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void 외부_승인이_확인되면_저장_승인을_호출하고_기존_결과를_반환한다() {
        Payment pending = payment(PaymentProvider.KAKAOPAY, PaymentStatus.PENDING, "order-42");
        Payment approved = payment(PaymentProvider.KAKAOPAY, PaymentStatus.APPROVED, "order-42");
        when(transactions.findForConfirmation(OWNER_ID, PAYMENT_ID)).thenReturn(pending);
        when(portOne.getPayment("order-42")).thenReturn(Optional.of(external("PAID", 9_900L, "channel-kakao-test")));
        when(transactions.approve(eq(OWNER_ID), eq(PAYMENT_ID), eq("transaction-42"), any(LocalDateTime.class)))
                .thenReturn(approved);

        PaymentResponse result = service.confirm(OWNER_ID, PAYMENT_ID);

        assertThat(result.status()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(result.paymentId()).isEqualTo(PAYMENT_ID);
        verify(transactions).approve(eq(OWNER_ID), eq(PAYMENT_ID), eq("transaction-42"), any(LocalDateTime.class));
    }

    @Test
    void 확정된_결제는_외부에_다시_조회하지_않고_저장_결과를_반환한다() {
        Payment approved = payment(PaymentProvider.TOSS_PAY, PaymentStatus.APPROVED, "order-done");
        when(transactions.findForConfirmation(OWNER_ID, PAYMENT_ID)).thenReturn(approved);

        PaymentResponse result = service.confirm(OWNER_ID, PAYMENT_ID);

        assertThat(result.status()).isEqualTo(PaymentStatus.APPROVED);
        verify(portOne, never()).getPayment(anyString());
    }

    @ParameterizedTest
    @CsvSource({"KAKAOPAY, channel-kakao-test", "TOSS_PAY, channel-toss-test"})
    void 확정된_PG_거절은_FAILED와_PAYMENT_DECLINED로_기록한다(PaymentProvider provider, String channelKey) {
        Payment pending = payment(provider, PaymentStatus.PENDING, "order-42");
        Payment failed = payment(provider, PaymentStatus.FAILED, "order-42");
        when(failed.getFailureCode()).thenReturn(PaymentFailureCode.PAYMENT_DECLINED);
        when(transactions.findForConfirmation(OWNER_ID, PAYMENT_ID)).thenReturn(pending);
        when(portOne.getPayment("order-42")).thenReturn(Optional.of(external("FAILED", 9_900L, channelKey)));
        when(transactions.fail(OWNER_ID, PAYMENT_ID, PaymentFailureCode.PAYMENT_DECLINED)).thenReturn(failed);

        PaymentResponse result = service.confirm(OWNER_ID, PAYMENT_ID);

        assertThat(result.status()).isEqualTo(PaymentStatus.FAILED);
        assertThat(result.failureCode()).isEqualTo(PaymentFailureCode.PAYMENT_DECLINED);
        verify(transactions, never()).approve(anyLong(), anyLong(), anyString(), any(LocalDateTime.class));
    }

    @Test
    void 확정된_사용자_취소는_FAILED와_PAYMENT_CANCELLED로_기록한다() {
        Payment pending = payment(PaymentProvider.TOSS_PAY, PaymentStatus.PENDING, "order-42");
        Payment failed = payment(PaymentProvider.TOSS_PAY, PaymentStatus.FAILED, "order-42");
        when(failed.getFailureCode()).thenReturn(PaymentFailureCode.PAYMENT_CANCELLED);
        when(transactions.findForConfirmation(OWNER_ID, PAYMENT_ID)).thenReturn(pending);
        when(portOne.getPayment("order-42")).thenReturn(Optional.of(external("CANCELLED", 9_900L, "channel-toss-test")));
        when(transactions.fail(OWNER_ID, PAYMENT_ID, PaymentFailureCode.PAYMENT_CANCELLED)).thenReturn(failed);

        PaymentResponse result = service.confirm(OWNER_ID, PAYMENT_ID);

        assertThat(result.status()).isEqualTo(PaymentStatus.FAILED);
        assertThat(result.failureCode()).isEqualTo(PaymentFailureCode.PAYMENT_CANCELLED);
    }

    @Test
    void PG_응답을_확정할_수_없으면_미확정_오류를_내고_결제_상태를_저장하지_않는다() {
        Payment pending = payment(PaymentProvider.KAKAOPAY, PaymentStatus.PENDING, "order-42");
        when(transactions.findForConfirmation(OWNER_ID, PAYMENT_ID)).thenReturn(pending);
        when(portOne.getPayment("order-42")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.confirm(OWNER_ID, PAYMENT_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.PAYMENT_RESULT_UNCONFIRMED);
        verify(transactions, never()).approve(anyLong(), anyLong(), anyString(), any(LocalDateTime.class));
        verify(transactions, never()).fail(anyLong(), anyLong(), any(PaymentFailureCode.class));
    }

    @Test
    void PG_통신_시간초과는_미확정으로_남긴다() {
        Payment pending = payment(PaymentProvider.KAKAOPAY, PaymentStatus.PENDING, "order-42");
        when(transactions.findForConfirmation(OWNER_ID, PAYMENT_ID)).thenReturn(pending);
        when(portOne.getPayment("order-42")).thenThrow(new ResourceAccessException("timeout"));

        assertThatThrownBy(() -> service.confirm(OWNER_ID, PAYMENT_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.PAYMENT_RESULT_UNCONFIRMED);
        verify(transactions, never()).approve(anyLong(), anyLong(), anyString(), any(LocalDateTime.class));
        verify(transactions, never()).fail(anyLong(), anyLong(), any(PaymentFailureCode.class));
    }

    @Test
    void 아직_결제_완료가_아닌_PG_상태는_실패가_아니라_미확정으로_남긴다() {
        Payment pending = payment(PaymentProvider.KAKAOPAY, PaymentStatus.PENDING, "order-42");
        when(transactions.findForConfirmation(OWNER_ID, PAYMENT_ID)).thenReturn(pending);
        when(portOne.getPayment("order-42")).thenReturn(Optional.of(external("READY", 9_900L, "channel-kakao-test")));

        assertThatThrownBy(() -> service.confirm(OWNER_ID, PAYMENT_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.PAYMENT_RESULT_UNCONFIRMED);
        verify(transactions, never()).fail(anyLong(), anyLong(), any(PaymentFailureCode.class));
    }

    @Test
    void 다른_주문_ID로_연결된_PG_응답은_승인을_거절한다() {
        Payment pending = payment(PaymentProvider.KAKAOPAY, PaymentStatus.PENDING, "order-42");
        when(transactions.findForConfirmation(OWNER_ID, PAYMENT_ID)).thenReturn(pending);
        when(portOne.getPayment("order-42")).thenReturn(Optional.of(new PortOnePaymentResponse(
                "different-order",
                "transaction-42",
                "PAID",
                "store-test",
                "KRW",
                new PortOnePaymentResponse.Channel("channel-kakao-test"),
                new PortOnePaymentResponse.Amount(9_900L),
                null
        )));

        assertThatThrownBy(() -> service.confirm(OWNER_ID, PAYMENT_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.CONFLICT);
        verify(transactions, never()).approve(anyLong(), anyLong(), anyString(), any(LocalDateTime.class));
    }

    @Test
    void 금액이_준비_기록과_다르면_승인을_거절한다() {
        Payment pending = payment(PaymentProvider.KAKAOPAY, PaymentStatus.PENDING, "order-42");
        when(transactions.findForConfirmation(OWNER_ID, PAYMENT_ID)).thenReturn(pending);
        when(portOne.getPayment("order-42")).thenReturn(Optional.of(external("PAID", 10_000L, "channel-kakao-test")));

        assertThatThrownBy(() -> service.confirm(OWNER_ID, PAYMENT_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.CONFLICT);
        verify(transactions, never()).approve(anyLong(), anyLong(), anyString(), any(LocalDateTime.class));
    }

    @Test
    void 선택한_결제사_채널과_PG_응답의_채널이_다르면_승인을_거절한다() {
        Payment pending = payment(PaymentProvider.KAKAOPAY, PaymentStatus.PENDING, "order-42");
        when(transactions.findForConfirmation(OWNER_ID, PAYMENT_ID)).thenReturn(pending);
        when(portOne.getPayment("order-42")).thenReturn(Optional.of(external("PAID", 9_900L, "channel-other")));

        assertThatThrownBy(() -> service.confirm(OWNER_ID, PAYMENT_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.CONFLICT);
        verify(transactions, never()).approve(anyLong(), anyLong(), anyString(), any(LocalDateTime.class));
    }

    @Test
    void 상점이나_통화가_준비_정보와_다르면_승인을_거절한다() {
        Payment pending = payment(PaymentProvider.KAKAOPAY, PaymentStatus.PENDING, "order-42");
        when(transactions.findForConfirmation(OWNER_ID, PAYMENT_ID)).thenReturn(pending);
        when(portOne.getPayment("order-42")).thenReturn(Optional.of(external(
                "PAID",
                9_900L,
                "channel-kakao-test",
                "different-store",
                "USD"
        )));

        assertThatThrownBy(() -> service.confirm(OWNER_ID, PAYMENT_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.CONFLICT);
        verify(transactions, never()).approve(anyLong(), anyLong(), anyString(), any(LocalDateTime.class));
    }

    @Test
    void 승인후_DB_저장_실패는_문의가_필요한_예외로_변환한다() {
        Payment pending = payment(PaymentProvider.KAKAOPAY, PaymentStatus.PENDING, "order-42");
        when(transactions.findForConfirmation(OWNER_ID, PAYMENT_ID)).thenReturn(pending);
        when(portOne.getPayment("order-42")).thenReturn(Optional.of(external("PAID", 9_900L, "channel-kakao-test")));
        when(transactions.approve(eq(OWNER_ID), eq(PAYMENT_ID), eq("transaction-42"), any(LocalDateTime.class)))
                .thenThrow(new DataIntegrityViolationException("저장 실패"));

        assertThatThrownBy(() -> service.confirm(OWNER_ID, PAYMENT_ID))
                .isInstanceOf(PaymentApprovalPersistenceException.class)
                .hasCauseInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 잘못된_페이지_요청은_입력_오류로_거절한다() {
        assertThatThrownBy(() -> service.list(OWNER_ID, -1, 20))
                .isInstanceOf(InvalidFieldException.class)
                .extracting(exception -> ((InvalidFieldException) exception).error())
                .extracting(error -> error.field(), error -> error.code())
                .containsExactly("page", FieldErrorCode.OUT_OF_RANGE);
    }

    @Test
    void 결제_상세에서_다른_점주의_결제는_찾을_수_없음으로_처리한다() {
        when(payments.findByIdAndOwner_Id(PAYMENT_ID, OWNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.detail(OWNER_ID, PAYMENT_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void 환불_후_결제_상세는_성공_결과와_환불_불가를_서버_기록으로_반환한다() {
        Payment approved = payment(PaymentProvider.KAKAOPAY, PaymentStatus.APPROVED, "order-42");
        Refund succeeded = refund(approved, RefundStatus.SUCCEEDED, "refund-key", "portone-key", "cancel-42");
        when(payments.findByIdAndOwner_Id(PAYMENT_ID, OWNER_ID)).thenReturn(Optional.of(approved));
        when(entitlementService.responseFor(approved)).thenReturn(null);
        when(refunds.findTopByPayment_IdAndStatusNotOrderByRequestedAtDescIdDesc(
                PAYMENT_ID, RefundStatus.PENDING)).thenReturn(Optional.of(succeeded));
        when(refunds.existsByPayment_IdAndStatus(PAYMENT_ID, RefundStatus.SUCCEEDED)).thenReturn(true);

        PaymentResponse response = service.detail(OWNER_ID, PAYMENT_ID);

        assertThat(response.refundStatus()).isEqualTo(RefundStatus.SUCCEEDED);
        assertThat(response.refundable()).isFalse();
        assertThat(response.entitlement()).isNull();
    }

    @Test
    void 결제_목록은_요청한_페이지_크기로_조회한다() {
        when(payments.findAllByOwner_IdOrderByRequestedAtDescIdDesc(eq(OWNER_ID), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(2, 25), 0));

        PaymentListResponse result = service.list(OWNER_ID, 2, 25);

        assertThat(result.items()).isEmpty();
        assertThat(result.page()).isEqualTo(2);
        assertThat(result.size()).isEqualTo(25);
        verify(payments).findAllByOwner_IdOrderByRequestedAtDescIdDesc(OWNER_ID, PageRequest.of(2, 25));
    }

    @Test
    void 결제_목록의_연관_데이터는_결제별이_아닌_페이지_단위로_조회한다() {
        Payment first = payment(PaymentProvider.KAKAOPAY, PaymentStatus.PENDING, "order-42");
        Payment second = payment(PaymentProvider.TOSS_PAY, PaymentStatus.FAILED, "order-43");
        when(second.getId()).thenReturn(43L);
        when(payments.findAllByOwner_IdOrderByRequestedAtDescIdDesc(eq(OWNER_ID), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(first, second), PageRequest.of(0, 20), 2));
        when(entitlements.findAllByPayment_IdIn(List.of(PAYMENT_ID, 43L))).thenReturn(List.of());
        when(refunds.findAllByPayment_IdInOrderByPayment_IdAscRequestedAtDescIdDesc(List.of(PAYMENT_ID, 43L)))
                .thenReturn(List.of());

        PaymentListResponse result = service.list(OWNER_ID, 0, 20);

        assertThat(result.items()).hasSize(2);
        assertThat(result.items()).extracting(PaymentResponse::status)
                .containsExactly(PaymentStatus.PENDING, PaymentStatus.FAILED);
        verify(entitlements).findAllByPayment_IdIn(List.of(PAYMENT_ID, 43L));
        verify(refunds).findAllByPayment_IdInOrderByPayment_IdAscRequestedAtDescIdDesc(
                List.of(PAYMENT_ID, 43L));
        verify(entitlementService, never()).responseFor(any(Payment.class));
        verify(refunds, never()).findTopByPayment_IdAndStatusNotOrderByRequestedAtDescIdDesc(
                anyLong(), eq(RefundStatus.PENDING));
    }

    @Test
    void 결제_목록은_가장_최근의_확정_환불_상태를_표시하고_성공_환불을_환불_가능_대상에서_제외한다() {
        Payment approved = payment(PaymentProvider.KAKAOPAY, PaymentStatus.APPROVED, "order-42");
        Entitlement entitlement = mock(Entitlement.class);
        when(entitlement.getId()).thenReturn(71L);
        when(entitlement.getPayment()).thenReturn(approved);
        when(entitlement.getAcquiredAt()).thenReturn(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        EntitlementResponse entitlementResponse = new EntitlementResponse(
                OffsetDateTime.parse("2026-12-07T12:00:00Z"),
                OffsetDateTime.parse("2026-12-07T12:00:00Z"),
                OffsetDateTime.parse("2027-01-06T12:00:00Z"));
        Refund latestSucceeded = refund(approved, RefundStatus.SUCCEEDED, "success", "success-key", "success-id");
        Refund olderFailed = refund(approved, RefundStatus.FAILED, "failed", "failed-key", "failed-id");
        when(payments.findAllByOwner_IdOrderByRequestedAtDescIdDesc(eq(OWNER_ID), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(approved), PageRequest.of(0, 20), 1));
        when(entitlements.findAllByPayment_IdIn(List.of(PAYMENT_ID))).thenReturn(List.of(entitlement));
        when(refunds.findAllByPayment_IdInOrderByPayment_IdAscRequestedAtDescIdDesc(List.of(PAYMENT_ID)))
                .thenReturn(List.of(latestSucceeded, olderFailed))
                .thenReturn(List.of(olderFailed));
        when(entitlementService.responseFor(entitlement)).thenReturn(entitlementResponse);
        when(entitlementService.latestUnrefunded(OWNER_ID)).thenReturn(entitlement);

        PaymentResponse response = service.list(OWNER_ID, 0, 20).items().getFirst();

        assertThat(response.refundStatus()).isEqualTo(RefundStatus.SUCCEEDED);
        assertThat(response.entitlement()).isEqualTo(entitlementResponse);
        assertThat(response.refundable()).isFalse();

        PaymentResponse failedRefundResponse = service.list(OWNER_ID, 0, 20).items().getFirst();

        assertThat(failedRefundResponse.refundStatus()).isEqualTo(RefundStatus.FAILED);
        assertThat(failedRefundResponse.entitlement()).isEqualTo(entitlementResponse);
        assertThat(failedRefundResponse.refundable()).isTrue();
        verify(entitlementService).latestUnrefunded(OWNER_ID);
    }

    @Test
    void 전액_취소_성공과_결제의_CANCELLED_상태를_확인한_뒤에만_환불을_확정한다() {
        Payment approved = payment(PaymentProvider.KAKAOPAY, PaymentStatus.APPROVED, "order-42");
        Refund pendingRefund = refund(approved, RefundStatus.PENDING, "request-key", "portone-key", null);
        when(transactions.prepareRefund(eq(OWNER_ID), eq(PAYMENT_ID), eq("request-key"),
                anyString(), any(LocalDateTime.class)))
                .thenReturn(new PreparedRefund(approved, pendingRefund, true));
        when(portOne.cancelPayment("order-42", "StockFlow refund portone-key", "portone-key"))
                .thenReturn(new PortOneCancellationResponse(new PortOneCancellationResponse.Cancellation(
                        "SUCCEEDED", "cancel-42", "pg-cancel-42", 9_900L,
                        "StockFlow refund portone-key", "2026-12-07T12:00:00Z", "2026-12-07T12:00:01Z")));
        Refund refundWithProviderId = refund(
                approved, RefundStatus.PENDING, "request-key", "portone-key", "cancel-42");
        when(transactions.rememberProviderRefundId(OWNER_ID, PAYMENT_ID, 71L, "cancel-42"))
                .thenReturn(refundWithProviderId);
        when(portOne.getPayment("order-42")).thenReturn(Optional.of(cancelledExternal(
                "StockFlow refund portone-key", "cancel-42")));
        Refund succeeded = refund(approved, RefundStatus.SUCCEEDED, "request-key", "portone-key", "cancel-42");
        when(transactions.resolveRefund(eq(OWNER_ID), eq(PAYMENT_ID), eq(71L), eq(RefundStatus.SUCCEEDED),
                eq("cancel-42"), any(LocalDateTime.class))).thenReturn(succeeded);

        RefundResponse result = service.refund(OWNER_ID, PAYMENT_ID, "request-key");

        assertThat(result.refundId()).isEqualTo(71L);
        assertThat(result.paymentId()).isEqualTo(PAYMENT_ID);
        assertThat(result.status()).isEqualTo(RefundStatus.SUCCEEDED);
        verify(transactions).resolveRefund(eq(OWNER_ID), eq(PAYMENT_ID), eq(71L),
                eq(RefundStatus.SUCCEEDED), eq("cancel-42"), any(LocalDateTime.class));
    }

    @Test
    void 토스페이먼츠도_전액_취소가_확인된_경우에만_환불을_확정한다() {
        Payment approved = payment(PaymentProvider.TOSS_PAY, PaymentStatus.APPROVED, "order-toss-42");
        Refund pendingRefund = refund(approved, RefundStatus.PENDING, "toss-request", "toss-portone-key", null);
        when(transactions.prepareRefund(eq(OWNER_ID), eq(PAYMENT_ID), eq("toss-request"),
                anyString(), any(LocalDateTime.class)))
                .thenReturn(new PreparedRefund(approved, pendingRefund, true));
        when(portOne.cancelPayment("order-toss-42", "StockFlow refund toss-portone-key", "toss-portone-key"))
                .thenReturn(new PortOneCancellationResponse(new PortOneCancellationResponse.Cancellation(
                        "SUCCEEDED", "toss-cancel-42", "pg-toss-cancel-42", 9_900L,
                        "StockFlow refund toss-portone-key", "2026-12-07T12:00:00Z", "2026-12-07T12:00:01Z")));
        Refund refundWithProviderId = refund(
                approved, RefundStatus.PENDING, "toss-request", "toss-portone-key", "toss-cancel-42");
        when(transactions.rememberProviderRefundId(OWNER_ID, PAYMENT_ID, 71L, "toss-cancel-42"))
                .thenReturn(refundWithProviderId);
        when(portOne.getPayment("order-toss-42")).thenReturn(Optional.of(cancelledExternal(
                "order-toss-42", "StockFlow refund toss-portone-key", "toss-cancel-42", "channel-toss-test")));
        Refund succeeded = refund(
                approved, RefundStatus.SUCCEEDED, "toss-request", "toss-portone-key", "toss-cancel-42");
        when(transactions.resolveRefund(eq(OWNER_ID), eq(PAYMENT_ID), eq(71L), eq(RefundStatus.SUCCEEDED),
                eq("toss-cancel-42"), any(LocalDateTime.class))).thenReturn(succeeded);

        RefundResponse result = service.refund(OWNER_ID, PAYMENT_ID, "toss-request");

        assertThat(result.status()).isEqualTo(RefundStatus.SUCCEEDED);
        verify(portOne).cancelPayment("order-toss-42", "StockFlow refund toss-portone-key", "toss-portone-key");
    }

    @Test
    void PG_환불_확정_실패는_이용권을_유지하는_실패_결과로_저장한다() {
        Payment approved = payment(PaymentProvider.KAKAOPAY, PaymentStatus.APPROVED, "order-42");
        Refund pendingRefund = refund(approved, RefundStatus.PENDING, "failed-request", "failed-portone-key", null);
        when(transactions.prepareRefund(eq(OWNER_ID), eq(PAYMENT_ID), eq("failed-request"),
                anyString(), any(LocalDateTime.class)))
                .thenReturn(new PreparedRefund(approved, pendingRefund, true));
        when(portOne.cancelPayment("order-42", "StockFlow refund failed-portone-key", "failed-portone-key"))
                .thenReturn(new PortOneCancellationResponse(new PortOneCancellationResponse.Cancellation(
                        "FAILED", "failed-cancel-42", "pg-failed-cancel-42", 9_900L,
                        "StockFlow refund failed-portone-key", "2026-12-07T12:00:00Z", null)));
        Refund refundWithProviderId = refund(
                approved, RefundStatus.PENDING, "failed-request", "failed-portone-key", "failed-cancel-42");
        when(transactions.rememberProviderRefundId(OWNER_ID, PAYMENT_ID, 71L, "failed-cancel-42"))
                .thenReturn(refundWithProviderId);
        Refund failed = refund(
                approved, RefundStatus.FAILED, "failed-request", "failed-portone-key", "failed-cancel-42");
        when(transactions.resolveRefund(eq(OWNER_ID), eq(PAYMENT_ID), eq(71L), eq(RefundStatus.FAILED),
                eq("failed-cancel-42"), any(LocalDateTime.class))).thenReturn(failed);

        RefundResponse response = service.refund(OWNER_ID, PAYMENT_ID, "failed-request");

        assertThat(response.status()).isEqualTo(RefundStatus.FAILED);
        verify(transactions).resolveRefund(eq(OWNER_ID), eq(PAYMENT_ID), eq(71L), eq(RefundStatus.FAILED),
                eq("failed-cancel-42"), any(LocalDateTime.class));
        verify(entitlements, never()).findByPaymentId(PAYMENT_ID);
    }

    @Test
    void 같은_미확정_환불_재요청은_취소_POST를_다시_보내지_않고_기존_취소를_조회한다() {
        Payment approved = payment(PaymentProvider.KAKAOPAY, PaymentStatus.APPROVED, "order-42");
        Refund pendingRefund = refund(approved, RefundStatus.PENDING, "request-key", "portone-key", null);
        when(transactions.prepareRefund(eq(OWNER_ID), eq(PAYMENT_ID), eq("request-key"),
                anyString(), any(LocalDateTime.class)))
                .thenReturn(new PreparedRefund(approved, pendingRefund, false));
        when(portOne.getPayment("order-42")).thenReturn(Optional.of(cancelledExternal(
                "StockFlow refund portone-key", "cancel-42")));
        Refund succeeded = refund(approved, RefundStatus.SUCCEEDED, "request-key", "portone-key", "cancel-42");
        when(transactions.resolveRefund(eq(OWNER_ID), eq(PAYMENT_ID), eq(71L), eq(RefundStatus.SUCCEEDED),
                eq("cancel-42"), any(LocalDateTime.class))).thenReturn(succeeded);

        RefundResponse result = service.refund(OWNER_ID, PAYMENT_ID, "request-key");

        assertThat(result.status()).isEqualTo(RefundStatus.SUCCEEDED);
        verify(portOne, never()).cancelPayment(anyString(), anyString(), anyString());
    }

    @Test
    void PortOne의_REQUESTED_응답은_이용권을_원복하지_않고_미확정으로_남긴다() {
        Payment approved = payment(PaymentProvider.KAKAOPAY, PaymentStatus.APPROVED, "order-42");
        Refund pendingRefund = refund(approved, RefundStatus.PENDING, "request-key", "portone-key", null);
        when(transactions.prepareRefund(eq(OWNER_ID), eq(PAYMENT_ID), eq("request-key"),
                anyString(), any(LocalDateTime.class)))
                .thenReturn(new PreparedRefund(approved, pendingRefund, true));
        when(portOne.cancelPayment("order-42", "StockFlow refund portone-key", "portone-key"))
                .thenReturn(new PortOneCancellationResponse(new PortOneCancellationResponse.Cancellation(
                        "REQUESTED", "cancel-42", null, 9_900L,
                        "StockFlow refund portone-key", "2026-12-07T12:00:00Z", null)));
        Refund refundWithProviderId = refund(
                approved, RefundStatus.PENDING, "request-key", "portone-key", "cancel-42");
        when(transactions.rememberProviderRefundId(OWNER_ID, PAYMENT_ID, 71L, "cancel-42"))
                .thenReturn(refundWithProviderId);

        assertThatThrownBy(() -> service.refund(OWNER_ID, PAYMENT_ID, "request-key"))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.PAYMENT_RESULT_UNCONFIRMED);
        verify(transactions, never()).resolveRefund(anyLong(), anyLong(), anyLong(),
                any(RefundStatus.class), any(), any(LocalDateTime.class));
    }

    private Refund refund(Payment payment, RefundStatus status, String requestKey,
                          String portOneKey, String providerRefundId) {
        Refund refund = mock(Refund.class);
        when(refund.getId()).thenReturn(71L);
        when(refund.getPayment()).thenReturn(payment);
        when(refund.getStatus()).thenReturn(status);
        when(refund.getRequestKey()).thenReturn(requestKey);
        when(refund.getPortOneIdempotencyKey()).thenReturn(portOneKey);
        when(refund.getProviderRefundId()).thenReturn(providerRefundId);
        when(refund.getAmount()).thenReturn(9_900L);
        return refund;
    }

    private PortOnePaymentResponse cancelledExternal(String reason, String cancellationId) {
        return cancelledExternal("order-42", reason, cancellationId, "channel-kakao-test");
    }

    private PortOnePaymentResponse cancelledExternal(
            String orderId, String reason, String cancellationId, String channelKey) {
        return new PortOnePaymentResponse(
                orderId, "transaction-42", "CANCELLED", "store-test", "KRW",
                new PortOnePaymentResponse.Channel(channelKey),
                new PortOnePaymentResponse.Amount(9_900L),
                List.of(new PortOnePaymentResponse.Cancellation(
                        "SUCCEEDED", cancellationId, "pg-cancel-42", 9_900L, reason,
                        "2026-12-07T12:00:00Z", "2026-12-07T12:00:01Z"))
        );
    }

    private Payment payment(PaymentProvider provider, PaymentStatus status, String orderId) {
        Payment payment = mock(Payment.class);
        Owner owner = mock(Owner.class);
        when(owner.getId()).thenReturn(OWNER_ID);
        when(payment.getId()).thenReturn(PAYMENT_ID);
        when(payment.getOwner()).thenReturn(owner);
        when(payment.getProviderCode()).thenReturn(provider);
        when(payment.getAmount()).thenReturn(9_900L);
        when(payment.getStatus()).thenReturn(status);
        when(payment.getMerchantOrderId()).thenReturn(orderId);
        return payment;
    }

    private PortOnePaymentResponse external(String status, long amount, String channelKey) {
        return external(status, amount, channelKey, "store-test", "KRW");
    }

    private PortOnePaymentResponse external(
            String status,
            long amount,
            String channelKey,
            String storeId,
            String currency
    ) {
        return new PortOnePaymentResponse(
                "order-42",
                "transaction-42",
                status,
                storeId,
                currency,
                new PortOnePaymentResponse.Channel(channelKey),
                new PortOnePaymentResponse.Amount(amount),
                null
        );
    }
}
