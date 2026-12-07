package com.stockflow.stockflow.billing.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.billing.dto.CurrentEntitlementResponse;
import com.stockflow.stockflow.billing.service.EntitlementService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 현재 점주 이용권 상태 API를 제공 */
@RestController
@RequestMapping(path = "/api/entitlements", produces = MediaType.APPLICATION_JSON_VALUE)
public class EntitlementController {

    private final EntitlementService entitlements;

    public EntitlementController(EntitlementService entitlements) {
        this.entitlements = entitlements;
    }

    /** 로그인한 점주의 현재 이용권 상태를 조회 */
    @GetMapping("/current")
    public ResponseEntity<ApiResponse<CurrentEntitlementResponse>> current(
            @AuthenticationPrincipal AccountPrincipal principal
    ) {
        if (principal == null) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        if (principal.role() != AccountRole.OWNER) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        CurrentEntitlementResponse data = entitlements.current(principal.accountId());
        return ResponseEntity.ok(ApiResponse.success(200, data));
    }
}
