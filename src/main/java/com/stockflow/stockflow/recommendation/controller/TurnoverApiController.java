package com.stockflow.stockflow.recommendation.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.validation.RequestParameter;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.recommendation.dto.TurnoverResponse.Metrics;
import com.stockflow.stockflow.recommendation.dto.TurnoverResponse.Settings;
import com.stockflow.stockflow.recommendation.dto.TurnoverSettingsRequest;
import com.stockflow.stockflow.recommendation.service.TurnoverService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

/** 품목 회전율 조회와 점주 전용 수식 설정 API다. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/stores/{storeId}/items/{itemId}")
public class TurnoverApiController {
    private final TurnoverService turnover;

    @GetMapping("/turnover")
    public ApiResponse<Metrics> get(@AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId, @PathVariable long itemId,
            @RequestParam(required = false) String fromDate, @RequestParam(required = false) String toDate) {
        ids(storeId, itemId);
        return ApiResponse.success(200, turnover.get(principal, storeId, itemId, fromDate, toDate));
    }
    @GetMapping("/turnover-settings")
    public ApiResponse<Settings> settings(@AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId, @PathVariable long itemId) {
        ids(storeId, itemId);
        return ApiResponse.success(200, turnover.getSettings(principal, storeId, itemId));
    }
    @PutMapping("/turnover-settings")
    public ApiResponse<Settings> save(@AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId, @PathVariable long itemId, @RequestBody JsonNode body) {
        ids(storeId, itemId);
        return ApiResponse.success(200, turnover.saveSettings(principal, storeId, itemId, TurnoverSettingsRequest.parse(body)));
    }

    /** 회전율 조회와 설정 저장에 사용하는 점포·품목 ID를 검사한다. */
    private static void ids(long storeId, long itemId) {
        // 두 값이 모두 잘못된 경우에도 기존처럼 점포 오류를 먼저 반환한다.
        RequestParameter.requirePositiveId("storeId", storeId, "양의 점포 ID를 입력해 주세요.");
        RequestParameter.requirePositiveId("itemId", itemId, "양의 품목 ID를 입력해 주세요.");
    }
}
