package com.stockflow.stockflow.recommendation.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.recommendation.dto.DashboardResponse;
import com.stockflow.stockflow.recommendation.service.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** 선택한 점포의 월별 매출·순판매량 조회 API다. */
@RestController
@RequiredArgsConstructor
public class DashboardApiController {
    private final DashboardService dashboard;

    /** 양 끝 월을 포함하며 생략 시 최근 6개월을 조회한다. */
    @GetMapping("/api/stores/{storeId}/dashboard")
    public ApiResponse<DashboardResponse> get(@AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId, @RequestParam(required = false) String fromMonth,
            @RequestParam(required = false) String toMonth) {
        if (storeId <= 0) throw new InvalidFieldException("storeId", FieldErrorCode.OUT_OF_RANGE, "양의 점포 ID를 입력해 주세요.");
        return ApiResponse.success(200, dashboard.get(principal, storeId, fromMonth, toMonth));
    }
}
