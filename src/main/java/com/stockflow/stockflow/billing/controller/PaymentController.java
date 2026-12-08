package com.stockflow.stockflow.billing.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.billing.dto.PaymentListResponse;
import com.stockflow.stockflow.billing.dto.PaymentPrepareRequest;
import com.stockflow.stockflow.billing.dto.PaymentPrepareResponse;
import com.stockflow.stockflow.billing.dto.PaymentResponse;
import com.stockflow.stockflow.billing.dto.RefundResponse;
import com.stockflow.stockflow.billing.enums.PaymentProvider;
import com.stockflow.stockflow.billing.service.PaymentApprovalPersistenceException;
import com.stockflow.stockflow.billing.service.PaymentService;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 점주 결제와 환불 준비·결과 확인·내역 API를 제공 */
@RestController
@RequestMapping(path = "/api/payments", produces = MediaType.APPLICATION_JSON_VALUE)
public class PaymentController {
    private static final Logger log = LoggerFactory.getLogger(PaymentController.class);
    private static final int MAX_PAGE_SIZE = 100;
    private static final long MAX_PAGE = Integer.MAX_VALUE / MAX_PAGE_SIZE;

    private final PaymentService payments;

    public PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    /** 서버가 금액을 확정한 새 결제 또는 기존 멱등 결과를 반환 */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<PaymentPrepareResponse>> prepare(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestHeader(name = "Idempotency-Key", required = false) String requestKey,
            @RequestBody @jakarta.validation.Valid PaymentPrepareRequest request
    ) {
        PaymentService.Preparation result = payments.prepare(
                ownerId(principal),
                requestKey,
                PaymentProvider.valueOf(request.provider())
        );
        return ResponseEntity.status(result.httpStatus())
                .body(ApiResponse.success(result.httpStatus(), result.response()));
    }

    /** PortOne 조회 결과를 확인해 결제를 확정 */
    @PostMapping("/{paymentId}/approve")
    public ResponseEntity<ApiResponse<PaymentResponse>> approve(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long paymentId
    ) {
        return success(payments.confirm(ownerId(principal), paymentId));
    }

    /** 사용자 취소 응답을 계기로 PortOne 결과를 확인 */
    @PostMapping("/{paymentId}/checkout-cancellation")
    public ResponseEntity<ApiResponse<PaymentResponse>> checkoutCancellation(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long paymentId
    ) {
        return success(payments.confirm(ownerId(principal), paymentId));
    }

    /** 결제창 오류 응답을 계기로 PortOne 결과를 확인 */
    @PostMapping("/{paymentId}/checkout-failure")
    public ResponseEntity<ApiResponse<PaymentResponse>> checkoutFailure(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long paymentId
    ) {
        return success(payments.confirm(ownerId(principal), paymentId));
    }

    /** 점주 결제 내역을 페이지 단위로 조회 */
    @GetMapping
    public ResponseEntity<ApiResponse<PaymentListResponse>> list(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestParam(defaultValue = "0") long page,
            @RequestParam(defaultValue = "20") long size
    ) {
        int pageIndex = validatePage(page);
        int pageSize = validateSize(size);
        return success(payments.list(ownerId(principal), pageIndex, pageSize));
    }

    /** 점주 소유 결제의 저장된 결과를 조회 */
    @GetMapping("/{paymentId}")
    public ResponseEntity<ApiResponse<PaymentResponse>> detail(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long paymentId
    ) {
        return success(payments.detail(ownerId(principal), paymentId));
    }

    /** 점주 소유의 적격 결제에 전액 환불을 요청하거나 같은 요청 결과를 재확인한다. */
    @PostMapping("/{paymentId}/refunds")
    public ResponseEntity<ApiResponse<RefundResponse>> refund(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long paymentId,
            @RequestHeader(name = "Idempotency-Key", required = false) String requestKey
    ) {
        return success(payments.refund(ownerId(principal), paymentId, requestKey));
    }

    /** PG 승인 후 내부 저장이 실패한 경우 계약된 안내 문구를 반환 */
    @ExceptionHandler(PaymentApprovalPersistenceException.class)
    public ResponseEntity<ApiResponse<Void>> approvalPersistenceFailure(
            PaymentApprovalPersistenceException failure
    ) {
        Throwable cause = failure.getCause();
        log.error("Payment approval persistence failed ownerId={} paymentId={} traceId={} causeType={}",
                failure.ownerId(), failure.paymentId(), MDC.get("traceId"),
                cause == null ? "unknown" : cause.getClass().getSimpleName());
        return ResponseEntity.status(ErrorCode.INTERNAL_ERROR.status())
                .body(new ApiResponse<>(
                        ErrorCode.INTERNAL_ERROR.status(),
                        ErrorCode.INTERNAL_ERROR.name(),
                        "문의해주세요.",
                        null,
                        List.of(),
                        MDC.get("traceId")
                ));
    }

    private static long ownerId(AccountPrincipal principal) {
        if (principal == null) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        if (principal.role() != AccountRole.OWNER) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        return principal.accountId();
    }

    private static <T> ResponseEntity<ApiResponse<T>> success(T data) {
        return ResponseEntity.ok(ApiResponse.success(200, data));
    }

    private static int validatePage(long page) {
        if (page < 0 || page > MAX_PAGE) {
            throw new InvalidFieldException("page", FieldErrorCode.OUT_OF_RANGE, "입력값을 확인해 주세요.");
        }
        return (int) page;
    }

    private static int validateSize(long size) {
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidFieldException("size", FieldErrorCode.OUT_OF_RANGE, "입력값을 확인해 주세요.");
        }
        return (int) size;
    }
}
