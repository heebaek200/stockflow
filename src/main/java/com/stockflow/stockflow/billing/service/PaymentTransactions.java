package com.stockflow.stockflow.billing.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.billing.entity.Payment;
import com.stockflow.stockflow.billing.enums.PaymentFailureCode;
import com.stockflow.stockflow.billing.enums.PaymentProvider;
import com.stockflow.stockflow.billing.enums.PaymentStatus;
import com.stockflow.stockflow.billing.repository.BillingOwnerOperations;
import com.stockflow.stockflow.billing.repository.PaymentRepository;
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
    private final BillingOwnerOperations ownerOperations;
    private final EntitlementService entitlements;

    public PaymentTransactions(
            EntityManager entityManager,
            PaymentRepository payments,
            BillingOwnerOperations ownerOperations,
            EntitlementService entitlements
    ) {
        this.entityManager = entityManager;
        this.payments = payments;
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

    public record PreparedPayment(Payment payment, boolean created) {
    }
}
