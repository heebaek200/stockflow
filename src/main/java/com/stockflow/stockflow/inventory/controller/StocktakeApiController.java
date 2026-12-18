package com.stockflow.stockflow.inventory.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import static com.stockflow.stockflow._core.validation.RequestParameter.parseDate;
import static com.stockflow.stockflow._core.validation.RequestParameter.requireRange;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.inventory.dto.StocktakeRequest;
import com.stockflow.stockflow.inventory.dto.StocktakeResponse;
import com.stockflow.stockflow.inventory.service.StocktakeService;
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

/** 점포별 실사 등록과 실사 이력 조회를 제공한다. */
@RestController
@RequiredArgsConstructor
@RequestMapping(path = "/api/stores/{storeId}/stocktakes", produces = MediaType.APPLICATION_JSON_VALUE)
public class StocktakeApiController {

    private final StocktakeService stocktakes;

    /** 실물 수량을 저장하고 실사 ID와 반영 직후 현재고를 HTTP 201로 반환한다. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<StocktakeResponse.Created>> create(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @RequestBody JsonNode body) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);

        // 입력 검증을 마친 뒤 권한 확인과 실사 저장을 서비스에 맡긴다.
        StocktakeResponse.Created created = stocktakes.create(principal, storeId, StocktakeRequest.create(body));
        return ResponseEntity.status(201).body(ApiResponse.success(201, created));
    }

    /** 한국 업무일·품목으로 필터링한 점포의 실사 이력 목록을 반환한다. */
    @GetMapping
    public ApiResponse<StocktakeResponse.History> list(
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

        // 날짜의 형식은 여기서 검사하고, 시작일과 종료일의 순서는 서비스에서 검사한다.
        StocktakeResponse.History history = stocktakes.list(principal, storeId, parseDate(fromDate), parseDate(toDate),
                itemId, pagination);
        return ApiResponse.success(200, history);
    }
}
