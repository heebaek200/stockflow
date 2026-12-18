package com.stockflow.stockflow.inventory.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow._core.validation.RequestParameter;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.inventory.dto.InventoryRequest.InitialStockBody;
import com.stockflow.stockflow.inventory.dto.InventoryRequest.ItemBody;
import com.stockflow.stockflow.inventory.dto.InventoryResponse;
import com.stockflow.stockflow.inventory.service.InventoryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 점포별 품목과 현재고, 변동 이력 API를 제공한다. */
@RestController
@RequiredArgsConstructor
@RequestMapping(path = "/api/stores/{storeId}/items", produces = MediaType.APPLICATION_JSON_VALUE)
public class InventoryApiController {

    private final InventoryService inventory;

    /** 활성 품목을 페이지 단위로 조회한다. */
    @GetMapping
    public ApiResponse<InventoryResponse.ItemPage> list(
            @AuthenticationPrincipal AccountPrincipal principal, @PathVariable long storeId,
            @RequestParam(defaultValue = PaginationRequest.DEFAULT_PAGE) String page, @RequestParam(defaultValue = PaginationRequest.DEFAULT_SIZE) String size) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);
        PaginationRequest pagination = new PaginationRequest(page, size);
        return ApiResponse.success(200, inventory.list(principal, storeId, pagination));
    }

    /** 품목을 등록하고 생성한 품목 정보를 반환한다. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<InventoryResponse.ItemView>> create(
            @AuthenticationPrincipal AccountPrincipal principal, @PathVariable long storeId,
            @Valid @RequestBody ItemBody request) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);
        return ResponseEntity.status(201).body(
                ApiResponse.success(201, inventory.create(principal, storeId, request.validated())));
    }

    /** 지정한 활성 품목의 기본 정보와 경고 기준을 조회한다. */
    @GetMapping("/{itemId}")
    public ApiResponse<InventoryResponse.ItemView> get(
            @AuthenticationPrincipal AccountPrincipal principal, @PathVariable long storeId,
            @PathVariable long itemId) {
        requireItemPath(storeId, itemId);
        return ApiResponse.success(200, inventory.get(principal, storeId, itemId));
    }

    /** 품목 기본 정보와 경고 기준을 교체한다. */
    @PutMapping(path = "/{itemId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<InventoryResponse.ItemView> update(
            @AuthenticationPrincipal AccountPrincipal principal, @PathVariable long storeId,
            @PathVariable long itemId, @Valid @RequestBody ItemBody request) {
        requireItemPath(storeId, itemId);
        return ApiResponse.success(200, inventory.update(principal, storeId, itemId, request.validated()));
    }

    /** 품목을 논리 삭제하고 본문 없이 204를 반환한다. */
    @DeleteMapping("/{itemId}")
    public ResponseEntity<Void> delete(
            @AuthenticationPrincipal AccountPrincipal principal, @PathVariable long storeId,
            @PathVariable long itemId) {
        requireItemPath(storeId, itemId);
        inventory.delete(principal, storeId, itemId);
        return ResponseEntity.noContent().build();
    }

    /** 현재고 수량과 기준 단위, 재고 버전을 조회한다. */
    @GetMapping("/{itemId}/stock")
    public ApiResponse<InventoryResponse.Stock> stock(
            @AuthenticationPrincipal AccountPrincipal principal, @PathVariable long storeId,
            @PathVariable long itemId) {
        requireItemPath(storeId, itemId);
        return ApiResponse.success(200, inventory.stock(principal, storeId, itemId));
    }

    /** 요청 버전 이후의 변동과 조회 시점의 현재고를 반환한다. */
    @GetMapping("/{itemId}/stock/movements")
    public ApiResponse<InventoryResponse.Movements> movements(
            @AuthenticationPrincipal AccountPrincipal principal, @PathVariable long storeId,
            @PathVariable long itemId, @RequestParam(required = false) Long afterVersion) {
        requireItemPath(storeId, itemId);
        if (afterVersion == null) {
            throw new InvalidFieldException("afterVersion", FieldErrorCode.REQUIRED,
                    "조회 시작 버전을 입력해 주세요.");
        }
        requireRange("afterVersion", afterVersion, 0, Long.MAX_VALUE);
        return ApiResponse.success(200, inventory.movements(principal, storeId, itemId, afterVersion));
    }

    /** 최초 재고 수량을 기록하고 변동 ID와 반영 후 현재고를 반환한다. */
    @PostMapping(path = "/{itemId}/initial-stock", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<InventoryResponse.InitialStock>> initialStock(
            @AuthenticationPrincipal AccountPrincipal principal, @PathVariable long storeId,
            @PathVariable long itemId, @Valid @RequestBody InitialStockBody request) {
        requireItemPath(storeId, itemId);
        return ResponseEntity.status(201).body(ApiResponse.success(201,
                inventory.initialStock(principal, storeId, itemId, request.validatedQuantity())));
    }

    /** 점포와 품목 ID의 양수 범위를 확인한다. */
    private static void requireItemPath(long storeId, long itemId) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);
        requireRange("itemId", itemId, 1, Long.MAX_VALUE);
    }

    /** 품목 API의 기존 필드 오류 메시지를 유지하며 범위를 검사한다. */
    private static void requireRange(
            String field, long value, long minimum, long maximum) {
        // 리소스 ID는 1 이상, 재고 버전은 0 이상을 허용한다.
        RequestParameter.requireRange(
                field, value, minimum, maximum, "입력값을 확인해 주세요.");
    }
}
