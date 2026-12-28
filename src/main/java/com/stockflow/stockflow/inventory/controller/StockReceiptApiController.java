package com.stockflow.stockflow.inventory.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import static com.stockflow.stockflow._core.validation.RequestParameter.parseDate;
import static com.stockflow.stockflow._core.validation.RequestParameter.requireRange;
import com.stockflow.stockflow.inventory.dto.StockRequestKey;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.inventory.dto.QuantityCheckResponse;
import com.stockflow.stockflow.inventory.dto.StockReceiptRequest;
import com.stockflow.stockflow.inventory.dto.StockReceiptResponse;
import com.stockflow.stockflow.inventory.service.QuantityCheckService;
import com.stockflow.stockflow.inventory.service.StockReceiptService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 점포별 실입고 등록, 기간·품목별 목록 조회, 개별 상세 조회를 제공한다. */
@RestController
@RequiredArgsConstructor
@RequestMapping(path = "/api/stores/{storeId}/receipts", produces = MediaType.APPLICATION_JSON_VALUE)
public class StockReceiptApiController {

    private final StockReceiptService receipts;
    private final QuantityCheckService quantityChecks;

    /** 요청값을 검증하고, 생성한 입고 ID와 반영 직후 현재고를 HTTP 201로 반환한다. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<StockReceiptResponse.Created>> create(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @RequestHeader(name = "Idempotency-Key", required = false) String requestKey,
            @RequestBody StockReceiptRequest.Body request) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);

        // 시각과 모든 품목의 JSON 형식·범위 검사를 마친 뒤 등록 트랜잭션을 호출한다.
        StockReceiptResponse.Created created = receipts.create(principal, storeId, StockRequestKey.parse(requestKey),
                request.validated());

        // 실제 HTTP 상태와 공통 응답 본문의 status를 같은 값으로 반환한다.
        return ResponseEntity.status(201).body(ApiResponse.success(201, created));
    }

    /** 실입고 저장 전에 여러 품목의 이상 수량을 일괄 확인한다. */
    @PostMapping(path = "/quantity-check", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<QuantityCheckResponse.Receipt> checkQuantity(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @RequestBody StockReceiptRequest.QuantityCheck request) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);

        return ApiResponse.success(200,
                quantityChecks.checkReceipt(principal, storeId, request.validated()));
    }

    /** 한국 업무일과 품목 조건으로 입고 목록을 조회하고 전체 건수를 반환한다. */
    @GetMapping
    public ApiResponse<StockReceiptResponse.History> list(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @RequestParam(defaultValue = PaginationRequest.DEFAULT_PAGE) String page,
            @RequestParam(defaultValue = PaginationRequest.DEFAULT_SIZE) String size,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) Long itemId) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);

        PaginationRequest pagination = new PaginationRequest(page, size);
        if (itemId != null) {
            requireRange("itemId", itemId, 1, Long.MAX_VALUE);
        }

        // 날짜 생략은 null로 전달하고, 입력된 한국 업무일의 UTC 조회 범위는 서비스가 계산한다.
        StockReceiptResponse.History history = receipts.list(principal, storeId, parseDate(fromDate), parseDate(toDate),
                itemId, pagination);
        return ApiResponse.success(200, history);
    }

    /** 점포에 속한 입고 한 건의 최초 수량과 현재 유효 수량을 반환한다. */
    @GetMapping("/{receiptId}")
    public ApiResponse<StockReceiptResponse.Detail> get(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @PathVariable long receiptId) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);
        requireRange("receiptId", receiptId, 1, Long.MAX_VALUE);

        // 점포 ID와 입고 ID를 함께 전달해 서비스가 조회 권한과 입고 소속을 모두 검사한다.
        return ApiResponse.success(200, receipts.get(principal, storeId, receiptId));
    }
}
