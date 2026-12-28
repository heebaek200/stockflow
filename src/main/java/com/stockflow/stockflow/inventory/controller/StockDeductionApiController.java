package com.stockflow.stockflow.inventory.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import static com.stockflow.stockflow._core.validation.RequestParameter.parseDate;
import static com.stockflow.stockflow._core.validation.RequestParameter.requireRange;
import com.stockflow.stockflow.inventory.dto.StockRequestKey;
import org.springframework.web.bind.annotation.RequestHeader;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.inventory.dto.QuantityCheckResponse;
import com.stockflow.stockflow.inventory.dto.StockDeductionRequest;
import com.stockflow.stockflow.inventory.dto.StockDeductionResponse;
import com.stockflow.stockflow.inventory.service.QuantityCheckService;
import com.stockflow.stockflow.inventory.service.StockDeductionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** 점포별 판매·출고 등록과 판매 이력 조회 API를 제공한다. */
@RestController
@RequiredArgsConstructor
@RequestMapping(path = "/api/stores/{storeId}", produces = MediaType.APPLICATION_JSON_VALUE)
public class StockDeductionApiController {

    private final StockDeductionService deductions;
    private final QuantityCheckService quantityChecks;

    /** 판매를 등록하고 변동 ID와 차감 직후 현재고를 반환한다. */
    @PostMapping(path = "/sales", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<StockDeductionResponse.Created>> createSale(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @RequestHeader(name = "Idempotency-Key", required = false) String requestKey,
            @RequestBody JsonNode body) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);

        // JSON 정수 타입을 검사하고, 생략·null인 판매 금액을 0원으로 확정한 뒤 전달한다.
        StockDeductionRequest.Sale request = StockDeductionRequest.sale(body);
        return created(deductions.createSale(principal, storeId,
                StockRequestKey.parse(requestKey), request));
    }

    /** 판매 저장 전에 이상 수량을 확인하고 권한별 비교 결과를 반환한다. */
    @PostMapping(path = "/sales/quantity-check", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<QuantityCheckResponse.Sale> checkSaleQuantity(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @RequestBody JsonNode body) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);

        StockDeductionRequest.QuantityCheck request =
                StockDeductionRequest.quantityCheck(body);

        return ApiResponse.success(200,
                quantityChecks.checkSale(principal, storeId, request));
    }

    /** 소비·폐기·분실 출고를 등록하고 변동 ID와 차감 직후 현재고를 반환한다. */
    @PostMapping(path = "/issues", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<StockDeductionResponse.Created>> createIssue(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @RequestHeader(name = "Idempotency-Key", required = false) String requestKey,
            @RequestBody JsonNode body) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);

        // DTO에서 불리언 타입을 확인한 뒤, 서비스가 loss에 맞는 재고 변동 유형을 선택한다.
        StockDeductionRequest.Issue request = StockDeductionRequest.issue(body);
        return created(deductions.createIssue(principal, storeId,
                StockRequestKey.parse(requestKey), request));
    }

    /** 한국 업무일·품목 조건에 맞는 판매 목록과 전체 건수를 반환한다. */
    @GetMapping("/sales")
    public ApiResponse<StockDeductionResponse.History> listSales(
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

        // 날짜 생략은 조건 없음으로 전달한다. 시작일과 종료일의 순서는 서비스가 검사한다.
        StockDeductionResponse.History history = deductions.listSales(principal, storeId, parseDate(fromDate), parseDate(toDate),
                itemId, pagination);
        return ApiResponse.success(200, history);
    }

    /** 지정한 점포의 판매 한 건과 최초·유효 수량 및 금액을 반환한다. */
    @GetMapping("/sales/{saleId}")
    public ApiResponse<StockDeductionResponse.Sale> getSale(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @PathVariable long saleId) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);
        requireRange("saleId", saleId, 1, Long.MAX_VALUE);

        // 점포 ID와 판매 변동 ID를 함께 넘겨 소유 범위 안에서 원본 판매를 찾는다.
        return ApiResponse.success(200, deductions.getSale(principal, storeId, saleId));
    }

    /** 판매와 출고의 HTTP 상태와 응답 본문 상태를 모두 201로 설정한다. */
    private static ResponseEntity<ApiResponse<StockDeductionResponse.Created>> created(
            StockDeductionResponse.Created result) {
        return ResponseEntity.status(201).body(ApiResponse.success(201, result));
    }
}
