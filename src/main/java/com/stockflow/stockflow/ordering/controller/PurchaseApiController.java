package com.stockflow.stockflow.ordering.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow._core.validation.RequestParameter;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.ordering.service.PurchaseService;

import java.time.LocalDate;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import com.stockflow.stockflow.ordering.dto.PurchaseRequest;

/**
 * 점주 거래처와 점포별 발주 API다.
 */
@RestController
@RequestMapping("/api")
public class PurchaseApiController {
    private final PurchaseService service;

    public PurchaseApiController(PurchaseService service) {
        this.service = service;
    }

    /** 거래처·점포·발주 경로 ID에 기존 발주 API의 오류 문구를 사용한다. */
    private static void positive(String field, long value) {
        RequestParameter.requirePositiveId(field, value, "입력값을 확인해 주세요.");
    }

    /** 소유 거래처 목록을 조회한다. */
    @GetMapping("/suppliers")
    public ApiResponse<?> suppliers(@AuthenticationPrincipal AccountPrincipal user,
                                    @RequestParam(defaultValue = PaginationRequest.DEFAULT_PAGE) String page, @RequestParam(defaultValue = PaginationRequest.DEFAULT_SIZE) String size) {
        PaginationRequest pagination = new PaginationRequest(page, size);
        return ApiResponse.success(200, service.suppliers(user, pagination));
    }

    /** 거래처 이름과 필수 nullable 연락처를 검증해 등록한다. */
    @PostMapping("/suppliers")
    public ResponseEntity<?> createSupplier(@AuthenticationPrincipal AccountPrincipal user, @RequestBody PurchaseRequest.SupplierBody body) {
        PurchaseRequest.SupplierValues values = body.validated();
        return ResponseEntity.status(201).body(ApiResponse.success(201, service.createSupplier(user, values.name(), values.contact())));
    }

    /** 소유 거래처 상세를 조회한다. */
    @GetMapping("/suppliers/{supplierId}")
    public ApiResponse<?> supplier(@AuthenticationPrincipal AccountPrincipal user, @PathVariable long supplierId) {
        positive("supplierId", supplierId);
        return ApiResponse.success(200, service.supplier(user, supplierId));
    }

    /** 소유 거래처 기본 정보를 수정한다. */
    @PutMapping("/suppliers/{supplierId}")
    public ApiResponse<?> updateSupplier(@AuthenticationPrincipal AccountPrincipal user, @PathVariable long supplierId, @RequestBody PurchaseRequest.SupplierBody body) {
        positive("supplierId", supplierId);
        PurchaseRequest.SupplierValues values = body.validated();
        return ApiResponse.success(200, service.updateSupplier(user, supplierId, values.name(), values.contact()));
    }

    /** 소유 거래처를 논리 삭제한다. */
    @DeleteMapping("/suppliers/{supplierId}")
    public ResponseEntity<Void> deleteSupplier(@AuthenticationPrincipal AccountPrincipal user, @PathVariable long supplierId) {
        positive("supplierId", supplierId);
        service.deleteSupplier(user, supplierId);
        return ResponseEntity.noContent().build();
    }

    /** 점포별 발주를 날짜·품목으로 검색한다. */
    @GetMapping("/stores/{storeId}/orders")
    public ApiResponse<?> orders(@AuthenticationPrincipal AccountPrincipal user, @PathVariable long storeId,
                                 @RequestParam(defaultValue = PaginationRequest.DEFAULT_PAGE) String page, @RequestParam(defaultValue = PaginationRequest.DEFAULT_SIZE) String size,
                                 @RequestParam(required = false) LocalDate fromDate, @RequestParam(required = false) LocalDate toDate,
                                 @RequestParam(required = false) Long itemId) {
        positive("storeId", storeId);
        PaginationRequest pagination = new PaginationRequest(page, size);
        return ApiResponse.success(200, service.orders(user, storeId, fromDate, toDate, itemId, pagination));
    }

    /** 소유 발주 한 건을 조회한다. */
    @GetMapping("/stores/{storeId}/orders/{orderId}")
    public ApiResponse<?> order(@AuthenticationPrincipal AccountPrincipal user, @PathVariable long storeId, @PathVariable long orderId) {
        positive("storeId", storeId);
        positive("orderId", orderId);
        return ApiResponse.success(200, service.order(user, storeId, orderId));
    }

    /** 엄격한 JSON 타입 검증 후 다품목 발주를 등록한다. */
    @PostMapping("/stores/{storeId}/orders")
    public ResponseEntity<?> createOrder(@AuthenticationPrincipal AccountPrincipal user, @PathVariable long storeId, @RequestBody PurchaseRequest.OrderBody body) {
        positive("storeId", storeId);
        return ResponseEntity.status(201).body(ApiResponse.success(201, service.saveOrder(user, storeId, null, body.validated())));
    }

    /** 발주 헤더와 상세를 한 번에 교체한다. */
    @PutMapping("/stores/{storeId}/orders/{orderId}")
    public ApiResponse<?> updateOrder(@AuthenticationPrincipal AccountPrincipal user, @PathVariable long storeId, @PathVariable long orderId, @RequestBody PurchaseRequest.OrderBody body) {
        positive("storeId", storeId);
        positive("orderId", orderId);
        return ApiResponse.success(200, service.saveOrder(user, storeId, orderId, body.validated()));
    }

    /** 발주를 논리 삭제하고 상세 참조를 보존한다. */
    @DeleteMapping("/stores/{storeId}/orders/{orderId}")
    public ResponseEntity<Void> deleteOrder(@AuthenticationPrincipal AccountPrincipal user, @PathVariable long storeId, @PathVariable long orderId) {
        positive("storeId", storeId);
        positive("orderId", orderId);
        service.deleteOrder(user, storeId, orderId);
        return ResponseEntity.noContent().build();
    }
}
