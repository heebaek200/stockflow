package com.stockflow.stockflow.billing.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.billing.entity.Payment;
import com.stockflow.stockflow.billing.entity.Entitlement;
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
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 결제와 점주의 처리 중 참조를 하나의 DB 트랜잭션에서 갱신 */
@Service
public class PaymentTransactions {

    private final EntityManager entityManager;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final EntitlementRepository entitlementRows;
    private final BillingOwnerOperations ownerOperations;
    private final EntitlementService entitlements;

    public PaymentTransactions(
            EntityManager entityManager,
            PaymentRepository payments,
            RefundRepository refunds,
            EntitlementRepository entitlementRows,
            BillingOwnerOperations ownerOperations,
            EntitlementService entitlements
    ) {
        this.entityManager = entityManager;
        this.payments = payments;
        this.refunds = refunds;
        this.entitlementRows = entitlementRows;
        this.ownerOperations = ownerOperations;
        this.entitlements = entitlements;
    }

    /** 점주와 기존 요청을 잠근 뒤 새 결제 또는 멱등 응답을 결정 */
    @Transactional
    public PreparedPayment prepare(
            long ownerId,
            PaymentProvider provider,
            String requestKey,
            String merchantOrderId,
            long amount,
            LocalDateTime requestedAt
    ) {
        Owner owner = lockOwner(ownerId);
        Payment existing = payments.findByOwnerAndRequestKeyForUpdate(ownerId, requestKey).orElse(null);
        if (existing != null) {
            if (existing.getProviderCode() != provider) {
                throw new BusinessException(ErrorCode.CONFLICT);
            }
            if (existing.getStatus() == PaymentStatus.PENDING) {
                requirePendingOwner(owner, existing.getId());
            }
            return new PreparedPayment(existing, false);
        }

        if (owner.getPendingPayment() != null || owner.getPendingRefund() != null) {
            throw new BusinessException(ErrorCode.BILLING_OPERATION_IN_PROGRESS);
        }

        Payment payment = Payment.prepare(
                owner,
                provider,
                requestKey,
                merchantOrderId,
                amount,
                requestedAt
        );
        payment = payments.saveAndFlush(payment);
        ownerOperations.markPaymentPending(ownerId, payment.getId());
        return new PreparedPayment(payment, true);
    }

    /** 소유 결제를 잠금 조회하고, 처리 중 참조가 맞는지 확인 */
    @Transactional
    public Payment findForConfirmation(long ownerId, long paymentId) {
        Owner owner = lockOwner(ownerId);
        Payment payment = payments.findByIdAndOwnerIdForUpdate(paymentId, ownerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if (payment.getStatus() == PaymentStatus.PENDING) {
            requirePendingOwner(owner, paymentId);
        }
        return payment;
    }

    /** PG 승인 결과와 이용권을 같은 트랜잭션에서 확정 */
    @Transactional
    public Payment approve(long ownerId, long paymentId, String transactionId, LocalDateTime approvedAt) {
        Owner owner = lockOwner(ownerId);
        Payment payment = payments.findByIdAndOwnerIdForUpdate(paymentId, ownerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if (payment.getStatus() != PaymentStatus.PENDING) {
            return payment;
        }

        requirePendingOwner(owner, paymentId);
        if (transactionId != null) {
            payments.findByProviderPaymentId(payment.getProviderCode(), transactionId)
                    .filter(existing -> !Objects.equals(existing.getId(), payment.getId()))
                    .ifPresent(existing -> {
                        throw new BusinessException(ErrorCode.CONFLICT);
                    });
        }
        payment.approve(transactionId, approvedAt);
        entitlements.grantOnce(payment, approvedAt);
        ownerOperations.clearPendingPayment(ownerId, paymentId);
        return payment;
    }

    /** PG의 확정 실패 또는 취소와 처리 중 참조 해제를 함께 저장 */
    @Transactional
    public Payment fail(
            long ownerId,
            long paymentId,
            PaymentFailureCode failureCode
    ) {
        Owner owner = lockOwner(ownerId);
        Payment payment = payments.findByIdAndOwnerIdForUpdate(paymentId, ownerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if (payment.getStatus() != PaymentStatus.PENDING) {
            return payment;
        }

        requirePendingOwner(owner, paymentId);
        payment.fail(failureCode);
        ownerOperations.clearPendingPayment(ownerId, paymentId);
        return payment;
    }

    /** 환불 시도를 멱등 키로 재사용하거나 자격을 잠금 아래 재검증해 저장한다. */
    @Transactional
    public PreparedRefund prepareRefund(
            long ownerId,
            long paymentId,
            String requestKey,
            String portOneIdempotencyKey,
            LocalDateTime requestedAt
    ) {
        Owner owner = lockOwner(ownerId);
        Payment payment = payments.findByIdAndOwnerIdForUpdate(paymentId, ownerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        Refund existing = refunds.findByPaymentAndRequestKeyForUpdate(paymentId, requestKey).orElse(null);
        if (existing != null) {
            if (existing.getStatus() == RefundStatus.PENDING) {
                requirePendingRefund(owner, existing.getId());
            }
            return new PreparedRefund(payment, existing, false);
        }

        if (owner.getPendingPayment() != null || owner.getPendingRefund() != null) {
            throw new BusinessException(ErrorCode.BILLING_OPERATION_IN_PROGRESS);
        }
        if (payment.getStatus() != PaymentStatus.APPROVED
                || refunds.existsByPayment_IdAndStatus(paymentId, RefundStatus.PENDING)
                || refunds.existsByPayment_IdAndStatus(paymentId, RefundStatus.SUCCEEDED)) {
            throw new BusinessException(ErrorCode.REFUND_NOT_ELIGIBLE);
        }

        Entitlement latest = entitlements.latestUnrefunded(ownerId);
        Entitlement target = entitlementRows.findByPaymentId(paymentId).orElse(null);
        if (latest == null || target == null || !Objects.equals(latest.getId(), target.getId())
                || requestedAt.isAfter(target.getAcquiredAt().plusHours(24))) {
            throw new BusinessException(ErrorCode.REFUND_NOT_ELIGIBLE);
        }

        Refund refund = Refund.pending(
                payment, requestKey, portOneIdempotencyKey, payment.getAmount(), requestedAt);
        refund = refunds.saveAndFlush(refund);
        ownerOperations.markRefundPending(ownerId, refund.getId());
        return new PreparedRefund(payment, refund, true);
    }

    /** PortOne 응답에 포함된 취소 ID를 PENDING 환불에만 기록한다. */
    @Transactional
    public Refund rememberProviderRefundId(long ownerId, long paymentId, long refundId, String providerRefundId) {
        Owner owner = lockOwner(ownerId);
        payments.findByIdAndOwnerIdForUpdate(paymentId, ownerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        Refund refund = refunds.findByIdAndPaymentIdForUpdate(refundId, paymentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if (refund.getStatus() == RefundStatus.PENDING) {
            requirePendingRefund(owner, refundId);
            refund.rememberProviderRefundId(providerRefundId);
        }
        return refund;
    }

    /** 확정 취소 결과와 처리 중 참조를 한 트랜잭션에서 반영한다. */
    @Transactional
    public Refund resolveRefund(
            long ownerId,
            long paymentId,
            long refundId,
            RefundStatus status,
            String providerRefundId,
            LocalDateTime resolvedAt
    ) {
        Owner owner = lockOwner(ownerId);
        payments.findByIdAndOwnerIdForUpdate(paymentId, ownerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        Refund refund = refunds.findByIdAndPaymentIdForUpdate(refundId, paymentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if (refund.getStatus() != RefundStatus.PENDING) {
            return refund;
        }
        requirePendingRefund(owner, refundId);

        if (status == RefundStatus.SUCCEEDED) {
            refund.succeed(providerRefundId, resolvedAt);
        } else if (status == RefundStatus.FAILED) {
            refund.fail(providerRefundId, resolvedAt);
        } else {
            throw new IllegalArgumentException("환불 결과는 확정 상태여야 합니다.");
        }
        ownerOperations.clearPendingRefund(ownerId, refundId);
        return refund;
    }

    private Owner lockOwner(long ownerId) {
        Owner owner = entityManager.find(Owner.class, ownerId, LockModeType.PESSIMISTIC_WRITE);
        if (owner == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }
        return owner;
    }

    private static void requirePendingOwner(Owner owner, long paymentId) {
        Payment pendingPayment = owner.getPendingPayment();
        if (pendingPayment == null
                || !Objects.equals(pendingPayment.getId(), paymentId)
                || owner.getPendingRefund() != null) {
            throw new BusinessException(ErrorCode.BILLING_OPERATION_IN_PROGRESS);
        }
    }

    private static void requirePendingRefund(Owner owner, long refundId) {
        Refund pendingRefund = owner.getPendingRefund();
        if (pendingRefund == null
                || !Objects.equals(pendingRefund.getId(), refundId)
                || owner.getPendingPayment() != null) {
            throw new BusinessException(ErrorCode.BILLING_OPERATION_IN_PROGRESS);
        }
    }

    public record PreparedPayment(Payment payment, boolean created) {
    }

    public record PreparedRefund(Payment payment, Refund refund, boolean created) {
    }
}
