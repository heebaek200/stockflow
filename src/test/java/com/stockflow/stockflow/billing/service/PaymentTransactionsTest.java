package com.stockflow.stockflow.billing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.billing.entity.Entitlement;
import com.stockflow.stockflow.billing.entity.Payment;
import com.stockflow.stockflow.billing.entity.Refund;
import com.stockflow.stockflow.billing.enums.PaymentFailureCode;
import com.stockflow.stockflow.billing.enums.PaymentProvider;
import com.stockflow.stockflow.billing.enums.PaymentStatus;
import com.stockflow.stockflow.billing.enums.RefundStatus;
import com.stockflow.stockflow.billing.repository.BillingOwnerOperations;
import com.stockflow.stockflow.billing.repository.EntitlementRepository;
import com.stockflow.stockflow.billing.repository.PaymentRepository;
import com.stockflow.stockflow.billing.repository.RefundRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PaymentTransactionsTest {

    private static final long OWNER_ID = 7L;
    private static final long PAYMENT_ID = 42L;

    private final EntityManager entityManager = mock(EntityManager.class);
    private final PaymentRepository payments = mock(PaymentRepository.class);
    private final RefundRepository refunds = mock(RefundRepository.class);
    private final EntitlementRepository entitlementRows = mock(EntitlementRepository.class);
    private final BillingOwnerOperations ownerOperations = mock(BillingOwnerOperations.class);
    private final EntitlementService entitlements = mock(EntitlementService.class);
    private final PaymentTransactions transactions = new PaymentTransactions(
            entityManager,
            payments,
            refunds,
            entitlementRows,
            ownerOperations,
            entitlements
    );
    private Owner owner;

    @BeforeEach
    void setUp() {
        owner = mock(Owner.class);
        when(entityManager.find(Owner.class, OWNER_ID, LockModeType.PESSIMISTIC_WRITE)).thenReturn(owner);
    }

    @Test
    void 같은_키와_같은_결제사면_기존_결제를_반환한다() {
        Payment existing = payment(PaymentProvider.KAKAOPAY, PaymentStatus.PENDING);
        Payment pendingReference = mock(Payment.class);
        when(pendingReference.getId()).thenReturn(PAYMENT_ID);
        when(owner.getPendingPayment()).thenReturn(pendingReference);
        when(owner.getPendingRefund()).thenReturn(null);
        when(payments.findByOwnerAndRequestKeyForUpdate(OWNER_ID, "same-key"))
                .thenReturn(Optional.of(existing));

        PaymentTransactions.PreparedPayment result = transactions.prepare(
                OWNER_ID,
                PaymentProvider.KAKAOPAY,
                "same-key",
                "unused-new-order",
                9_900L,
                LocalDateTime.of(2026, 12, 7, 12, 0)
        );

        assertThat(result.payment()).isSameAs(existing);
        assertThat(result.created()).isFalse();
        verify(payments, never()).saveAndFlush(any(Payment.class));
    }

    @Test
    void 같은_키에_다른_결제사를_요청하면_충돌로_거절한다() {
        Payment existing = payment(PaymentProvider.KAKAOPAY, PaymentStatus.APPROVED);
        when(payments.findByOwnerAndRequestKeyForUpdate(OWNER_ID, "same-key"))
                .thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> transactions.prepare(
                OWNER_ID,
                PaymentProvider.TOSS_PAY,
                "same-key",
                "another-order",
                9_900L,
                LocalDateTime.of(2026, 12, 7, 12, 0)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.CONFLICT);
        verify(payments, never()).saveAndFlush(any(Payment.class));
    }

    @Test
    void 다른_결제나_환불이_처리_중이면_새_준비를_거절한다() {
        Payment pendingReference = mock(Payment.class);
        when(owner.getPendingPayment()).thenReturn(pendingReference);
        when(owner.getPendingRefund()).thenReturn(null);
        when(payments.findByOwnerAndRequestKeyForUpdate(OWNER_ID, "new-key"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> transactions.prepare(
                OWNER_ID,
                PaymentProvider.KAKAOPAY,
                "new-key",
                "new-order",
                9_900L,
                LocalDateTime.of(2026, 12, 7, 12, 0)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.BILLING_OPERATION_IN_PROGRESS);
        verify(payments, never()).saveAndFlush(any(Payment.class));
    }

    @Test
    void 미확정_환불이_있으면_새_결제_준비를_거절한다() {
        Refund pendingRefund = mock(Refund.class);
        when(owner.getPendingPayment()).thenReturn(null);
        when(owner.getPendingRefund()).thenReturn(pendingRefund);
        when(payments.findByOwnerAndRequestKeyForUpdate(OWNER_ID, "new-key"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> transactions.prepare(
                OWNER_ID,
                PaymentProvider.KAKAOPAY,
                "new-key",
                "new-order",
                9_900L,
                LocalDateTime.of(2026, 12, 8, 12, 0)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.BILLING_OPERATION_IN_PROGRESS);
        verify(payments, never()).saveAndFlush(any(Payment.class));
    }

    @Test
    void 새_준비는_점주_행_잠금과_한_트랜잭션의_처리중_참조를_사용한다() {
        when(owner.getPendingPayment()).thenReturn(null);
        when(owner.getPendingRefund()).thenReturn(null);
        when(payments.findByOwnerAndRequestKeyForUpdate(OWNER_ID, "new-key"))
                .thenReturn(Optional.empty());
        Payment saved = payment(PaymentProvider.KAKAOPAY, PaymentStatus.PENDING);
        when(payments.saveAndFlush(any(Payment.class))).thenReturn(saved);

        PaymentTransactions.PreparedPayment result = transactions.prepare(
                OWNER_ID,
                PaymentProvider.KAKAOPAY,
                "new-key",
                "new-order",
                9_900L,
                LocalDateTime.of(2026, 12, 7, 12, 0)
        );

        assertThat(result.created()).isTrue();
        verify(entityManager).find(Owner.class, OWNER_ID, LockModeType.PESSIMISTIC_WRITE);
        verify(ownerOperations).markPaymentPending(OWNER_ID, PAYMENT_ID);
    }

    @Test
    void 승인과_이용권_부여는_점주와_결제_잠금_아래서_함께_실행한다() {
        Payment pending = payment(PaymentProvider.KAKAOPAY, PaymentStatus.PENDING);
        Payment pendingReference = mock(Payment.class);
        when(pendingReference.getId()).thenReturn(PAYMENT_ID);
        when(owner.getPendingPayment()).thenReturn(pendingReference);
        when(owner.getPendingRefund()).thenReturn(null);
        when(payments.findByIdAndOwnerIdForUpdate(PAYMENT_ID, OWNER_ID))
                .thenReturn(Optional.of(pending));
        LocalDateTime approvedAt = LocalDateTime.of(2026, 12, 7, 12, 0);

        Payment result = transactions.approve(OWNER_ID, PAYMENT_ID, "transaction-42", approvedAt);

        assertThat(result).isSameAs(pending);
        verify(entityManager).find(Owner.class, OWNER_ID, LockModeType.PESSIMISTIC_WRITE);
        verify(payments).findByIdAndOwnerIdForUpdate(PAYMENT_ID, OWNER_ID);
        verify(pending).approve("transaction-42", approvedAt);
        verify(entitlements).grantOnce(pending, approvedAt);
        verify(ownerOperations).clearPendingPayment(OWNER_ID, PAYMENT_ID);
    }

    @Test
    void 이미_확정된_결제에_승인을_반복해도_이용권을_다시_부여하지_않는다() {
        Payment approved = payment(PaymentProvider.TOSS_PAY, PaymentStatus.APPROVED);
        when(payments.findByIdAndOwnerIdForUpdate(PAYMENT_ID, OWNER_ID))
                .thenReturn(Optional.of(approved));

        Payment result = transactions.approve(
                OWNER_ID,
                PAYMENT_ID,
                "transaction-42",
                LocalDateTime.of(2026, 12, 7, 12, 0)
        );

        assertThat(result).isSameAs(approved);
        verify(entitlements, never()).grantOnce(any(Payment.class), any(LocalDateTime.class));
        verify(ownerOperations, never()).clearPendingPayment(OWNER_ID, PAYMENT_ID);
    }

    @Test
    void 확정된_실패는_결제_상태와_처리중_참조를_같이_정리한다() {
        Payment pending = payment(PaymentProvider.KAKAOPAY, PaymentStatus.PENDING);
        Payment pendingReference = mock(Payment.class);
        when(pendingReference.getId()).thenReturn(PAYMENT_ID);
        when(owner.getPendingPayment()).thenReturn(pendingReference);
        when(owner.getPendingRefund()).thenReturn(null);
        when(payments.findByIdAndOwnerIdForUpdate(PAYMENT_ID, OWNER_ID))
                .thenReturn(Optional.of(pending));

        transactions.fail(OWNER_ID, PAYMENT_ID, PaymentFailureCode.PAYMENT_DECLINED);

        verify(pending).fail(PaymentFailureCode.PAYMENT_DECLINED);
        verify(ownerOperations).clearPendingPayment(OWNER_ID, PAYMENT_ID);
        verify(entitlements, never()).grantOnce(any(Payment.class), any(LocalDateTime.class));
    }

    @Test
    void 최신_이용권의_24시간_경계는_환불을_허용하고_점주의_처리중_환불로_기록한다() {
        Payment approved = payment(PaymentProvider.KAKAOPAY, PaymentStatus.APPROVED);
        Entitlement latest = mock(Entitlement.class);
        when(latest.getId()).thenReturn(300L);
        when(latest.getAcquiredAt()).thenReturn(LocalDateTime.of(2026, 12, 7, 12, 0));
        when(approved.getAmount()).thenReturn(9_900L);
        when(payments.findByIdAndOwnerIdForUpdate(PAYMENT_ID, OWNER_ID)).thenReturn(Optional.of(approved));
        when(refunds.findByPaymentAndRequestKeyForUpdate(PAYMENT_ID, "refund-key"))
                .thenReturn(Optional.empty());
        when(refunds.existsByPayment_IdAndStatus(PAYMENT_ID, RefundStatus.PENDING)).thenReturn(false);
        when(refunds.existsByPayment_IdAndStatus(PAYMENT_ID, RefundStatus.SUCCEEDED)).thenReturn(false);
        when(entitlements.latestUnrefunded(OWNER_ID)).thenReturn(latest);
        when(entitlementRows.findByPaymentId(PAYMENT_ID)).thenReturn(Optional.of(latest));
        Refund saved = mock(Refund.class);
        when(saved.getId()).thenReturn(501L);
        when(refunds.saveAndFlush(any(Refund.class))).thenReturn(saved);

        PaymentTransactions.PreparedRefund result = transactions.prepareRefund(
                OWNER_ID, PAYMENT_ID, "refund-key", "portone-key",
                LocalDateTime.of(2026, 12, 8, 12, 0));

        assertThat(result.created()).isTrue();
        assertThat(result.refund()).isSameAs(saved);
        verify(ownerOperations).markRefundPending(OWNER_ID, 501L);
    }

    @Test
    void 같은_키의_미확정_환불은_기존_시도를_재사용한다() {
        Refund existing = mock(Refund.class);
        when(existing.getId()).thenReturn(501L);
        when(existing.getStatus()).thenReturn(RefundStatus.PENDING);
        Refund pendingReference = mock(Refund.class);
        when(pendingReference.getId()).thenReturn(501L);
        when(owner.getPendingRefund()).thenReturn(pendingReference);
        when(owner.getPendingPayment()).thenReturn(null);
        Payment approved = payment(PaymentProvider.TOSS_PAY, PaymentStatus.APPROVED);
        when(payments.findByIdAndOwnerIdForUpdate(PAYMENT_ID, OWNER_ID))
                .thenReturn(Optional.of(approved));
        when(refunds.findByPaymentAndRequestKeyForUpdate(PAYMENT_ID, "same-key"))
                .thenReturn(Optional.of(existing));

        PaymentTransactions.PreparedRefund result = transactions.prepareRefund(
                OWNER_ID, PAYMENT_ID, "same-key", "unused-new-portone-key",
                LocalDateTime.of(2026, 12, 8, 12, 0));

        assertThat(result.created()).isFalse();
        assertThat(result.refund()).isSameAs(existing);
        verify(refunds, never()).saveAndFlush(any(Refund.class));
    }

    @Test
    void 이십사시간을_초과한_환불은_새_환불행을_만들지_않는다() {
        Payment approved = payment(PaymentProvider.TOSS_PAY, PaymentStatus.APPROVED);
        Entitlement latest = mock(Entitlement.class);
        when(latest.getId()).thenReturn(300L);
        when(latest.getAcquiredAt()).thenReturn(LocalDateTime.of(2026, 12, 7, 12, 0));
        when(payments.findByIdAndOwnerIdForUpdate(PAYMENT_ID, OWNER_ID)).thenReturn(Optional.of(approved));
        when(refunds.findByPaymentAndRequestKeyForUpdate(PAYMENT_ID, "late-key"))
                .thenReturn(Optional.empty());
        when(refunds.existsByPayment_IdAndStatus(PAYMENT_ID, RefundStatus.PENDING)).thenReturn(false);
        when(refunds.existsByPayment_IdAndStatus(PAYMENT_ID, RefundStatus.SUCCEEDED)).thenReturn(false);
        when(entitlements.latestUnrefunded(OWNER_ID)).thenReturn(latest);
        when(entitlementRows.findByPaymentId(PAYMENT_ID)).thenReturn(Optional.of(latest));

        assertThatThrownBy(() -> transactions.prepareRefund(
                OWNER_ID, PAYMENT_ID, "late-key", "portone-key",
                LocalDateTime.of(2026, 12, 8, 12, 0, 0, 1)))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.REFUND_NOT_ELIGIBLE);
        verify(refunds, never()).saveAndFlush(any(Refund.class));
    }

    @Test
    void 최신이_아닌_결제의_환불은_거절한다() {
        Payment approved = payment(PaymentProvider.KAKAOPAY, PaymentStatus.APPROVED);
        Entitlement latest = mock(Entitlement.class);
        Entitlement target = mock(Entitlement.class);
        when(latest.getId()).thenReturn(301L);
        when(target.getId()).thenReturn(300L);
        when(target.getAcquiredAt()).thenReturn(LocalDateTime.of(2026, 12, 8, 11, 0));
        when(payments.findByIdAndOwnerIdForUpdate(PAYMENT_ID, OWNER_ID)).thenReturn(Optional.of(approved));
        when(refunds.findByPaymentAndRequestKeyForUpdate(PAYMENT_ID, "old-payment-key"))
                .thenReturn(Optional.empty());
        when(refunds.existsByPayment_IdAndStatus(PAYMENT_ID, RefundStatus.PENDING)).thenReturn(false);
        when(refunds.existsByPayment_IdAndStatus(PAYMENT_ID, RefundStatus.SUCCEEDED)).thenReturn(false);
        when(entitlements.latestUnrefunded(OWNER_ID)).thenReturn(latest);
        when(entitlementRows.findByPaymentId(PAYMENT_ID)).thenReturn(Optional.of(target));

        assertThatThrownBy(() -> transactions.prepareRefund(
                OWNER_ID, PAYMENT_ID, "old-payment-key", "portone-key",
                LocalDateTime.of(2026, 12, 8, 12, 0)))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.REFUND_NOT_ELIGIBLE);
        verify(refunds, never()).saveAndFlush(any(Refund.class));
    }

    @Test
    void 실패한_환불은_자격이_남아있으면_새_요청키로_다시_접수한다() {
        Payment approved = payment(PaymentProvider.TOSS_PAY, PaymentStatus.APPROVED);
        when(approved.getAmount()).thenReturn(9_900L);
        Entitlement latest = mock(Entitlement.class);
        when(latest.getId()).thenReturn(300L);
        when(latest.getAcquiredAt()).thenReturn(LocalDateTime.of(2026, 12, 8, 11, 0));
        when(payments.findByIdAndOwnerIdForUpdate(PAYMENT_ID, OWNER_ID)).thenReturn(Optional.of(approved));
        when(refunds.findByPaymentAndRequestKeyForUpdate(PAYMENT_ID, "retry-key"))
                .thenReturn(Optional.empty());
        when(refunds.existsByPayment_IdAndStatus(PAYMENT_ID, RefundStatus.PENDING)).thenReturn(false);
        when(refunds.existsByPayment_IdAndStatus(PAYMENT_ID, RefundStatus.SUCCEEDED)).thenReturn(false);
        when(entitlements.latestUnrefunded(OWNER_ID)).thenReturn(latest);
        when(entitlementRows.findByPaymentId(PAYMENT_ID)).thenReturn(Optional.of(latest));
        Refund failed = mock(Refund.class);
        when(failed.getId()).thenReturn(502L);
        when(failed.getStatus()).thenReturn(RefundStatus.FAILED);
        when(refunds.saveAndFlush(any(Refund.class))).thenReturn(failed);

        PaymentTransactions.PreparedRefund result = transactions.prepareRefund(
                OWNER_ID, PAYMENT_ID, "retry-key", "new-portone-key",
                LocalDateTime.of(2026, 12, 8, 12, 0));

        assertThat(result.created()).isTrue();
        assertThat(result.refund()).isSameAs(failed);
        verify(ownerOperations).markRefundPending(OWNER_ID, failed.getId());
    }

    @Test
    void 다른_계정의_결제는_환불할_수_없다() {
        when(payments.findByIdAndOwnerIdForUpdate(PAYMENT_ID, OWNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transactions.prepareRefund(
                OWNER_ID, PAYMENT_ID, "foreign-key", "portone-key",
                LocalDateTime.of(2026, 12, 8, 12, 0)))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
        verify(refunds, never()).saveAndFlush(any(Refund.class));
    }

    private Payment payment(PaymentProvider provider, PaymentStatus status) {
        Payment payment = mock(Payment.class);
        when(payment.getId()).thenReturn(PAYMENT_ID);
        when(payment.getProviderCode()).thenReturn(provider);
        when(payment.getStatus()).thenReturn(status);
        return payment;
    }
}
