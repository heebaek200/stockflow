package com.stockflow.stockflow.billing.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.billing.client.PaymentProviderChannel;
import com.stockflow.stockflow.billing.client.dto.PortOnePaymentResponse;
import com.stockflow.stockflow.billing.client.dto.PortOneCancellationResponse;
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
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.HashMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;

/** BIL-001 결제 준비, 결과 확인 및 조회를 제공 */
@Service
public class PaymentService {

    private static final long AMOUNT = 9_900L;
    private static final String ORDER_NAME = "StockFlow 이용권 30일";
    private static final String CURRENCY = "KRW";
    private static final String CHECKOUT_CURRENCY = "CURRENCY_KRW";
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_PAGE = Integer.MAX_VALUE / MAX_PAGE_SIZE;
    private static final Set<String> PROVIDER_PAYMENT_ID_CONSTRAINTS = Set.of(
            "uq_payment_provider_code_provider_payment_id",
            "uq_payment_provider_code"
    );

    private final PaymentTransactions transactions;
    private final PaymentRepository payments;
    private final EntitlementRepository entitlements;
    private final RefundRepository refunds;
    private final EntitlementService entitlementService;
    private final PortOnePaymentClient portOne;
    private final Map<PaymentProvider, PaymentProviderChannel> providerChannels;
    private final Clock clock;

    public PaymentService(
            PaymentTransactions transactions,
            PaymentRepository payments,
            EntitlementRepository entitlements,
            RefundRepository refunds,
            EntitlementService entitlementService,
            PortOnePaymentClient portOne,
            List<PaymentProviderChannel> providerChannels,
            Clock clock
    ) {
        this.transactions = transactions;
        this.payments = payments;
        this.entitlements = entitlements;
        this.refunds = refunds;
        this.entitlementService = entitlementService;
        this.portOne = portOne;
        this.providerChannels = providerChannels.stream().collect(Collectors.toUnmodifiableMap(
                PaymentProviderChannel::provider,
                Function.identity()));
        this.clock = clock;
    }

    /** 서버가 금액과 PortOne 주문 ID를 정해 결제 준비를 저장 */
    public Preparation prepare(long ownerId, String requestKey, PaymentProvider provider) {
        validateRequestKey(requestKey);
        PaymentProviderChannel channel = channel(provider);
        requireCheckoutConfiguration(channel);

        PreparedPayment prepared = transactions.prepare(
                ownerId,
                provider,
                requestKey,
                "sf-" + UUID.randomUUID(),
                AMOUNT,
                now()
        );
        Payment payment = prepared.payment();

        if (!prepared.created() && payment.getStatus() == PaymentStatus.PENDING) {
            payment = reconcilePendingPrepare(payment, channel);
        }

        PaymentPrepareResponse response = new PaymentPrepareResponse(
                payment.getId(),
                payment.getProviderCode(),
                payment.getAmount(),
                payment.getStatus(),
                payment.getStatus() == PaymentStatus.PENDING ? checkout(payment, channel) : null
        );
        return new Preparation(response, prepared.created() ? 201 : 200);
    }

    /** 승인·사용자 취소·결제창 실패 요청을 모두 PortOne 조회로 판정 */
    public PaymentResponse confirm(long ownerId, long paymentId) {
        Payment payment = transactions.findForConfirmation(ownerId, paymentId);
        if (payment.getStatus() != PaymentStatus.PENDING) {
            return response(payment);
        }

        PortOnePaymentResponse external = query(payment)
                .orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_RESULT_UNCONFIRMED));
        validateExternalPayment(payment, external);
        return response(applyExternalResult(payment, external));
    }

    /** 최신 이용권의 전액 환불을 접수하고 PortOne에서 확정된 결과만 반영한다. */
    public RefundResponse refund(long ownerId, long paymentId, String requestKey) {
        validateRequestKey(requestKey);
        PreparedRefund prepared = transactions.prepareRefund(
                ownerId,
                paymentId,
                requestKey,
                UUID.randomUUID().toString(),
                now()
        );
        Refund refund = prepared.refund();
        if (refund.getStatus() != RefundStatus.PENDING) {
            return refundResponse(refund);
        }

        if (!prepared.created()) {
            return reconcileRefund(prepared.payment(), refund);
        }

        PortOneCancellationResponse result;
        try {
            result = portOne.cancelPayment(
                    prepared.payment().getMerchantOrderId(),
                    refundReason(refund),
                    refund.getPortOneIdempotencyKey()
            );
        } catch (RestClientException uncertain) {
            // 응답 유실 뒤 취소 POST를 반복하지 않고 결제에 기록된 같은 시도를 조회한다.
            return reconcileRefund(prepared.payment(), refund);
        }

        PortOneCancellationResponse.Cancellation cancellation =
                result == null ? null : result.cancellation();
        if (cancellation == null) {
            return reconcileRefund(prepared.payment(), refund);
        }

        String providerRefundId = cancellation.id();
        if (providerRefundId != null) {
            refund = transactions.rememberProviderRefundId(
                    ownerId, paymentId, refund.getId(), providerRefundId);
        }
        if (!refundReason(refund).equals(cancellation.reason())
                || !Objects.equals(refund.getAmount(), cancellation.totalAmount())) {
            throw new BusinessException(ErrorCode.PAYMENT_RESULT_UNCONFIRMED);
        }

        if ("FAILED".equals(cancellation.status())) {
            return refundResponse(transactions.resolveRefund(
                    ownerId, paymentId, refund.getId(), RefundStatus.FAILED,
                    providerRefundId, now()));
        }
        if (!"SUCCEEDED".equals(cancellation.status())) {
            throw new BusinessException(ErrorCode.PAYMENT_RESULT_UNCONFIRMED);
        }
        return confirmRefundSuccess(prepared.payment(), refund, providerRefundId);
    }

    /** 점주의 결제 목록을 계약된 최신 요청 순서로 반환 */
    @Transactional(readOnly = true)
    public PaymentListResponse list(long ownerId, int page, int size) {
        if (page < 0 || page > MAX_PAGE) {
            throw new InvalidFieldException("page", FieldErrorCode.OUT_OF_RANGE, "입력값을 확인해 주세요.");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidFieldException("size", FieldErrorCode.OUT_OF_RANGE, "입력값을 확인해 주세요.");
        }
        Page<Payment> result = payments.findAllByOwner_IdOrderByRequestedAtDescIdDesc(
                ownerId,
                PageRequest.of(page, size)
        );
        List<Payment> pagePayments = result.getContent();
        List<Long> paymentIds = pagePayments.stream().map(Payment::getId).toList();
        Map<Long, Entitlement> entitlementByPayment = paymentIds.isEmpty()
                ? Map.of()
                : entitlements.findAllByPayment_IdIn(paymentIds).stream().collect(Collectors.toMap(
                        entitlement -> entitlement.getPayment().getId(), Function.identity()));
        Map<Long, RefundSummary> refundByPayment = new HashMap<>();
        if (!paymentIds.isEmpty()) {
            for (Refund refund : refunds.findAllByPayment_IdInOrderByPayment_IdAscRequestedAtDescIdDesc(paymentIds)) {
                Long paymentId = refund.getPayment().getId();
                RefundSummary summary = refundByPayment.computeIfAbsent(paymentId, ignored -> new RefundSummary());
                if (refund.getStatus() == RefundStatus.SUCCEEDED) {
                    summary.succeeded = true;
                }
                if (refund.getStatus() == RefundStatus.PENDING) {
                    summary.pending = true;
                } else if (summary.latestResolvedStatus == null) {
                    // Repository 정렬이 결제별 최신순이므로 첫 번째 확정 환불이 기존 표시 기준과 같다.
                    summary.latestResolvedStatus = refund.getStatus();
                }
            }
        }
        boolean needsLatestEntitlement = pagePayments.stream().anyMatch(payment -> {
            RefundSummary summary = refundByPayment.get(payment.getId());
            return payment.getStatus() == PaymentStatus.APPROVED
                    && entitlementByPayment.containsKey(payment.getId())
                    && (summary == null || (!summary.succeeded && !summary.pending));
        });
        Entitlement latestUnrefunded = needsLatestEntitlement
                ? entitlementService.latestUnrefunded(ownerId)
                : null;
        return new PaymentListResponse(
                pagePayments.stream().map(payment -> listResponse(
                        payment,
                        entitlementByPayment.get(payment.getId()),
                        refundByPayment.get(payment.getId()),
                        latestUnrefunded
                )).toList(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements()
        );
    }

    /** 점주 소유 결제 한 건의 저장된 결과를 반환 */
    @Transactional(readOnly = true)
    public PaymentResponse detail(long ownerId, long paymentId) {
        Payment payment = payments.findByIdAndOwner_Id(paymentId, ownerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        return response(payment);
    }

    private Payment reconcilePendingPrepare(Payment payment, PaymentProviderChannel channel) {
        Optional<PortOnePaymentResponse> externalResult = query(payment);
        if (externalResult.isEmpty()) {
            // PortOne 조회 404는 실패 판정이 아니다. 같은 paymentId로 결제창 재시도를 허용
            return payment;
        }

        PortOnePaymentResponse external = externalResult.get();
        validateExternalPayment(payment, external);
        if ("READY".equals(external.status())) {
            return payment;
        }
        if ("PAID".equals(external.status())
                || "FAILED".equals(external.status())
                || "CANCELLED".equals(external.status())) {
            return applyExternalResult(payment, external);
        }
        throw new BusinessException(ErrorCode.PAYMENT_RESULT_UNCONFIRMED);
    }

    private Payment applyExternalResult(Payment payment, PortOnePaymentResponse external) {
        if ("PAID".equals(external.status())) {
            try {
                return transactions.approve(
                        payment.getOwner().getId(),
                        payment.getId(),
                        external.transactionId(),
                        now()
                );
            } catch (BusinessException failure) {
                throw failure;
            } catch (RuntimeException failure) {
                if (isProviderPaymentIdDuplicate(failure)) {
                    throw new BusinessException(ErrorCode.CONFLICT);
                }
                throw new PaymentApprovalPersistenceException(
                        payment.getOwner().getId(), payment.getId(), failure);
            }
        }
        if ("FAILED".equals(external.status())) {
            return transactions.fail(
                    payment.getOwner().getId(),
                    payment.getId(),
                    PaymentFailureCode.PAYMENT_DECLINED
            );
        }
        if ("CANCELLED".equals(external.status())) {
            return transactions.fail(
                    payment.getOwner().getId(),
                    payment.getId(),
                    PaymentFailureCode.PAYMENT_CANCELLED
            );
        }
        throw new BusinessException(ErrorCode.PAYMENT_RESULT_UNCONFIRMED);
    }

    private Optional<PortOnePaymentResponse> query(Payment payment) {
        try {
            return portOne.getPayment(payment.getMerchantOrderId());
        } catch (RestClientException failure) {
            throw new BusinessException(ErrorCode.PAYMENT_RESULT_UNCONFIRMED);
        }
    }

    private void validateExternalPayment(Payment payment, PortOnePaymentResponse external) {
        PaymentProviderChannel channel = channel(payment.getProviderCode());
        requireCheckoutConfiguration(channel);
        boolean matches = Objects.equals(payment.getMerchantOrderId(), external.id())
                && Objects.equals(portOne.storeId(), external.storeId())
                && external.channel() != null
                && Objects.equals(channel.channelKey(), external.channel().key())
                && Objects.equals(CURRENCY, external.currency())
                && external.amount() != null
                && Objects.equals(payment.getAmount(), external.amount().total());
        if (!matches) {
            throw new BusinessException(ErrorCode.CONFLICT);
        }
    }

    private PaymentResponse response(Payment payment) {
        EntitlementResponse entitlement = entitlementService.responseFor(payment);
        Refund refund = refunds.findTopByPayment_IdAndStatusNotOrderByRequestedAtDescIdDesc(
                payment.getId(),
                RefundStatus.PENDING
        ).orElse(null);
        return new PaymentResponse(
                payment.getId(),
                payment.getProviderCode(),
                payment.getAmount(),
                payment.getStatus(),
                payment.getFailureCode(),
                entitlement,
                refund == null ? null : refund.getStatus(),
                refundable(payment, entitlement)
        );
    }

    /** 배치 조회한 페이지 연관 데이터만 사용해 목록 응답을 구성 */
    private PaymentResponse listResponse(
            Payment payment,
            Entitlement entitlement,
            RefundSummary refundSummary,
            Entitlement latestUnrefunded
    ) {
        RefundSummary summary = refundSummary == null ? new RefundSummary() : refundSummary;
        EntitlementResponse entitlementResponse = entitlement == null
                ? null
                : entitlementService.responseFor(entitlement);
        boolean refundable = payment.getStatus() == PaymentStatus.APPROVED
                && entitlement != null
                && !summary.succeeded
                && !summary.pending
                && latestUnrefunded != null
                && Objects.equals(latestUnrefunded.getId(), entitlement.getId())
                && !now().isAfter(entitlement.getAcquiredAt().plusHours(24));
        return new PaymentResponse(
                payment.getId(),
                payment.getProviderCode(),
                payment.getAmount(),
                payment.getStatus(),
                payment.getFailureCode(),
                entitlementResponse,
                summary.latestResolvedStatus,
                refundable
        );
    }

    private static final class RefundSummary {
        private boolean succeeded;
        private boolean pending;
        private RefundStatus latestResolvedStatus;
    }

    private boolean refundable(Payment payment, EntitlementResponse response) {
        if (payment.getStatus() != PaymentStatus.APPROVED || response == null
                || refunds.existsByPayment_IdAndStatus(payment.getId(), RefundStatus.SUCCEEDED)
                || refunds.existsByPayment_IdAndStatus(payment.getId(), RefundStatus.PENDING)) {
            return false;
        }
        Entitlement latest = entitlementService.latestUnrefunded(payment.getOwner().getId());
        Entitlement thisEntitlement = entitlements.findByPaymentId(payment.getId()).orElse(null);
        return latest != null
                && thisEntitlement != null
                && Objects.equals(latest.getId(), thisEntitlement.getId())
                && !now().isAfter(thisEntitlement.getAcquiredAt().plusHours(24));
    }

    private RefundResponse reconcileRefund(Payment payment, Refund refund) {
        PortOnePaymentResponse external = query(payment)
                .orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_RESULT_UNCONFIRMED));
        validateExternalPayment(payment, external);
        PortOnePaymentResponse.Cancellation cancellation = external.cancellations() == null
                ? null
                : external.cancellations().stream()
                        .filter(value -> isSameRefundAttempt(refund, value))
                        .findFirst()
                        .orElse(null);
        if (cancellation == null || !Objects.equals(refund.getAmount(), cancellation.totalAmount())) {
            throw new BusinessException(ErrorCode.PAYMENT_RESULT_UNCONFIRMED);
        }

        if ("FAILED".equals(cancellation.status())) {
            return refundResponse(transactions.resolveRefund(
                    payment.getOwner().getId(), payment.getId(), refund.getId(), RefundStatus.FAILED,
                    cancellation.id(), now()));
        }
        if (!"SUCCEEDED".equals(cancellation.status())
                || !"CANCELLED".equals(external.status())
                || !Objects.equals(payment.getAmount(), external.amount().total())) {
            throw new BusinessException(ErrorCode.PAYMENT_RESULT_UNCONFIRMED);
        }
        return refundResponse(transactions.resolveRefund(
                payment.getOwner().getId(), payment.getId(), refund.getId(), RefundStatus.SUCCEEDED,
                cancellation.id(), now()));
    }

    private RefundResponse confirmRefundSuccess(Payment payment, Refund refund, String providerRefundId) {
        PortOnePaymentResponse external = query(payment)
                .orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_RESULT_UNCONFIRMED));
        validateExternalPayment(payment, external);
        PortOnePaymentResponse.Cancellation confirmed = external.cancellations() == null
                ? null
                : external.cancellations().stream()
                        .filter(value -> isSameRefundAttempt(refund, value))
                        .findFirst()
                        .orElse(null);
        if (confirmed == null
                || !"SUCCEEDED".equals(confirmed.status())
                || !"CANCELLED".equals(external.status())
                || !Objects.equals(refund.getAmount(), confirmed.totalAmount())
                || !Objects.equals(payment.getAmount(), external.amount().total())) {
            throw new BusinessException(ErrorCode.PAYMENT_RESULT_UNCONFIRMED);
        }
        return refundResponse(transactions.resolveRefund(
                payment.getOwner().getId(), payment.getId(), refund.getId(), RefundStatus.SUCCEEDED,
                providerRefundId == null ? confirmed.id() : providerRefundId, now()));
    }

    private static boolean isSameRefundAttempt(
            Refund refund,
            PortOnePaymentResponse.Cancellation cancellation
    ) {
        if (refund.getProviderRefundId() != null) {
            return Objects.equals(refund.getProviderRefundId(), cancellation.id());
        }
        return Objects.equals(refundReason(refund), cancellation.reason());
    }

    private static String refundReason(Refund refund) {
        // A stable opaque marker lets a retry identify this exact cancellation if the first response was lost.
        return "StockFlow refund " + refund.getPortOneIdempotencyKey();
    }

    private static RefundResponse refundResponse(Refund refund) {
        return new RefundResponse(refund.getId(), refund.getPayment().getId(), refund.getStatus());
    }

    private PaymentPrepareResponse.Checkout checkout(
            Payment payment,
            PaymentProviderChannel channel
    ) {
        requireCheckoutConfiguration(channel);
        return new PaymentPrepareResponse.Checkout(
                portOne.storeId(),
                channel.channelKey(),
                payment.getMerchantOrderId(),
                ORDER_NAME,
                payment.getAmount(),
                CHECKOUT_CURRENCY,
                "EASY_PAY"
        );
    }

    private PaymentProviderChannel channel(PaymentProvider provider) {
        PaymentProviderChannel channel = providerChannels.get(provider);
        if (channel == null) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
        return channel;
    }

    private void requireCheckoutConfiguration(PaymentProviderChannel channel) {
        if (portOne.storeId() == null || portOne.storeId().isBlank()
                || channel.channelKey() == null || channel.channelKey().isBlank()) {
            throw new IllegalStateException("PortOne 테스트 채널 설정이 필요합니다.");
        }
    }

    private static void validateRequestKey(String requestKey) {
        if (requestKey == null || requestKey.isBlank() || requestKey.length() > 100) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED);
        }
    }

    private static boolean isProviderPaymentIdDuplicate(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                    && isProviderPaymentIdConstraint(violation.getConstraintName())) {
                return true;
            }
            if (cause instanceof SQLException sql && sql.getErrorCode() == 1062) {
                String message = Objects.toString(sql.getMessage(), "").toLowerCase(java.util.Locale.ROOT);
                if (PROVIDER_PAYMENT_ID_CONSTRAINTS.stream().anyMatch(message::contains)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isProviderPaymentIdConstraint(String name) {
        return name != null && PROVIDER_PAYMENT_ID_CONSTRAINTS.stream()
                .anyMatch(constraint -> name.equals(constraint) || name.endsWith("." + constraint));
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    public record Preparation(PaymentPrepareResponse response, int httpStatus) {
    }
}
