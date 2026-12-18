package com.stockflow.stockflow.inventory.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.validation.JsonInput;
import com.stockflow.stockflow._core.validation.RequestParameter;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.inventory.service.StoreUsageDayService;
import com.stockflow.stockflow.inventory.service.StoreUsageDayService.Closure;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** 일별 판매·소비 입력 마감의 조회와 저장을 제공한다. */
@RestController
@RequiredArgsConstructor
@RequestMapping(path = "/api/stores/{storeId}/usage-days/{businessDate}/closure",
        produces = MediaType.APPLICATION_JSON_VALUE)
public class StoreUsageDayApiController {
    private final StoreUsageDayService usageDays;

    @GetMapping
    public ApiResponse<Closure> get(@AuthenticationPrincipal AccountPrincipal principal,
                                    @PathVariable long storeId, @PathVariable String businessDate) {
        return ApiResponse.success(200, usageDays.get(principal, storeId, parseDate(storeId, businessDate)));
    }

    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<Closure> save(@AuthenticationPrincipal AccountPrincipal principal,
                                     @PathVariable long storeId, @PathVariable String businessDate,
                                     @RequestBody ClosureRequest request) {
        return ApiResponse.success(200, usageDays.save(principal, storeId, parseDate(storeId, businessDate),
                request.validatedClosed()));
    }

    /** 점포 ID를 먼저 확인한 뒤 한국 업무일을 변환한다. */
    private static LocalDate parseDate(long storeId, String value) {
        // 점포 ID 오류가 날짜 오류보다 먼저 반환되도록 기존 순서를 유지한다.
        RequestParameter.requirePositiveId(
                "storeId", storeId, "양의 점포 ID를 입력해 주세요.");
        return RequestParameter.parseDate(value);
    }

    /** 마감 값은 JSON의 true 또는 false만 받는다. */
    public record ClosureRequest(JsonNode closed) {
        private boolean validatedClosed() {
            // 마감 여부는 필수이며 JSON true와 false만 허용한다.
            return JsonInput.requiredBoolean(
                    closed, "closed", "마감 여부를 입력해 주세요.");
        }
    }
}
