package com.stockflow.stockflow.inventory.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.inventory.service.StoreUsageDayService;
import com.stockflow.stockflow.inventory.service.StoreUsageDayService.Closure;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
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

    /** 경로의 점포 ID 범위와 YYYY-MM-DD 형식을 검사한다. */
    private static LocalDate parseDate(long storeId, String value) {
        if (storeId < 1) {
            throw new InvalidFieldException("storeId", FieldErrorCode.OUT_OF_RANGE,
                    "양의 점포 ID를 입력해 주세요.");
        }
        if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
    }

    /** 마감 값은 JSON의 true 또는 false만 받는다. */
    public record ClosureRequest(JsonNode closed) {
        private boolean validatedClosed() {
            if (closed == null || closed.isMissingNode() || closed.isNull()) {
                throw new InvalidFieldException("closed", FieldErrorCode.REQUIRED,
                        "마감 여부를 입력해 주세요.");
            }
            if (!closed.isBoolean()) {
                throw new BusinessException(ErrorCode.INVALID_REQUEST);
            }
            return closed.booleanValue();
        }
    }
}
