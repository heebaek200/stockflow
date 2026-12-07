package com.stockflow.stockflow.store.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.store.dto.StoreListResponse;
import com.stockflow.stockflow.store.dto.StoreRequest;
import com.stockflow.stockflow.store.dto.StoreResponse;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.service.StoreService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 점포 기본 정보의 목록·등록·상세·수정 API를 제공한다. */
@RestController
@RequestMapping(path = "/api/stores", produces = MediaType.APPLICATION_JSON_VALUE)
public class StoreApiController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_PAGE = Integer.MAX_VALUE / MAX_PAGE_SIZE;

    private final StoreService stores;

    public StoreApiController(StoreService stores) {
        this.stores = stores;
    }

    /** 인증된 점주가 점포 기본 정보와 선택 상권 정보를 등록한다. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<StoreResponse>> create(
            @AuthenticationPrincipal AccountPrincipal principal,
            @Valid @RequestBody StoreRequest request) {
        StoreResponse response = StoreResponse.from(stores.create(principal, request));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(HttpStatus.CREATED.value(), response));
    }

    /** 점주 소유 점포를 최신순 페이지로 조회한다. */
    @GetMapping
    public ResponseEntity<ApiResponse<StoreListResponse>> list(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestParam(defaultValue = "0") long page,
            @RequestParam(defaultValue = "20") long size) {
        int pageIndex = validatePage(page);
        int pageSize = validateSize(size);
        Page<Store> result = stores.list(principal, pageIndex, pageSize);
        return ResponseEntity.ok(ApiResponse.success(HttpStatus.OK.value(), StoreListResponse.from(result)));
    }

    /** 점주 소유 점포의 기본 정보와 상권 분류를 조회한다. */
    @GetMapping("/{storeId}")
    public ResponseEntity<ApiResponse<StoreResponse>> get(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId) {
        validateStoreId(storeId);
        return ResponseEntity.ok(ApiResponse.success(HttpStatus.OK.value(),
                StoreResponse.from(stores.get(principal, storeId))));
    }

    /** 점주 소유 점포의 기본 정보와 상권 분류를 수정한다. */
    @PutMapping(path = "/{storeId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<StoreResponse>> update(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @Valid @RequestBody StoreRequest request) {
        validateStoreId(storeId);
        return ResponseEntity.ok(ApiResponse.success(HttpStatus.OK.value(),
                StoreResponse.from(stores.update(principal, storeId, request))));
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

    private static void validateStoreId(long storeId) {
        if (storeId < 1) {
            throw new InvalidFieldException("storeId", FieldErrorCode.OUT_OF_RANGE, "입력값을 확인해 주세요.");
        }
    }
}
