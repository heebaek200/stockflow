package com.stockflow.stockflow.billing.repository;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Owner 엔티티를 수정하지 않고 결제 처리 참조만 관리 */
@Repository
public class BillingOwnerOperations {

    private final JdbcTemplate jdbcTemplate;

    public BillingOwnerOperations(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 저장된 준비 결제를 점주의 처리 중 결제로 기록 */
    public void markPaymentPending(long ownerId, long paymentId) {
        int updated = jdbcTemplate.update(
                "UPDATE owner SET pending_payment_id = ? WHERE id = ? AND pending_payment_id IS NULL",
                paymentId,
                ownerId
        );
        if (updated != 1) {
            throw new BusinessException(ErrorCode.BILLING_OPERATION_IN_PROGRESS);
        }
    }

    /** 결과가 확정된 결제와 일치할 때만 처리 중 참조를 해제 */
    public void clearPendingPayment(long ownerId, long paymentId) {
        int updated = jdbcTemplate.update(
                "UPDATE owner SET pending_payment_id = NULL WHERE id = ? AND pending_payment_id = ?",
                ownerId,
                paymentId
        );
        if (updated != 1) {
            throw new BusinessException(ErrorCode.BILLING_OPERATION_IN_PROGRESS);
        }
    }

    /** 저장된 환불을 점주의 처리 중 환불로 기록한다. */
    public void markRefundPending(long ownerId, long refundId) {
        int updated = jdbcTemplate.update(
                "UPDATE owner SET pending_refund_id = ? WHERE id = ? AND pending_payment_id IS NULL AND pending_refund_id IS NULL",
                refundId,
                ownerId
        );
        if (updated != 1) {
            throw new BusinessException(ErrorCode.BILLING_OPERATION_IN_PROGRESS);
        }
    }

    /** 확정된 환불과 일치할 때만 처리 중 참조를 해제한다. */
    public void clearPendingRefund(long ownerId, long refundId) {
        int updated = jdbcTemplate.update(
                "UPDATE owner SET pending_refund_id = NULL WHERE id = ? AND pending_refund_id = ?",
                ownerId,
                refundId
        );
        if (updated != 1) {
            throw new BusinessException(ErrorCode.BILLING_OPERATION_IN_PROGRESS);
        }
    }
}
