package com.stockflow.stockflow.inventory.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.inventory.dto.StocktakeRequest;
import com.stockflow.stockflow.inventory.dto.StocktakeResponse;
import com.stockflow.stockflow.inventory.service.StocktakeService;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;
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
    private static final int MAX_PAGE = 21_474_836;
    private static final int MAX_SIZE = 100;
    private static final Pattern BUSINESS_DATE_FORMAT =
            Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");

    private final StocktakeService stocktakes;

    /** 실물 수량을 저장하고 실사 ID와 반영 직후 현재고를 HTTP 201로 반환한다. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<StocktakeResponse.Created>> create(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @RequestBody JsonNode body) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);

        // 입력 검증을 마친 뒤 권한 확인과 실사 저장을 서비스에 맡긴다.
        var created = stocktakes.create(principal, storeId, StocktakeRequest.create(body));
        return ResponseEntity.status(201).body(ApiResponse.success(201, created));
    }

    /** 한국 업무일·품목으로 필터링한 점포의 실사 이력 목록을 반환한다. */
    @GetMapping
    public ApiResponse<StocktakeResponse.History> list(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @RequestParam(defaultValue = "0") long page,
            @RequestParam(defaultValue = "20") long size,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) Long itemId) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);
        requireRange("page", page, 0, MAX_PAGE);
        requireRange("size", size, 1, MAX_SIZE);
        if (itemId != null) {
            requireRange("itemId", itemId, 1, Long.MAX_VALUE);
        }

        // 날짜의 형식은 여기서 검사하고, 시작일과 종료일의 순서는 서비스에서 검사한다.
        var history = stocktakes.list(principal, storeId, parseDate(fromDate), parseDate(toDate),
                itemId, (int) page, (int) size);
        return ApiResponse.success(200, history);
    }

    /** 생략한 날짜는 조건 없음으로 처리하고, 지정한 날짜는 형식과 실재 여부를 검사한다. */
    private static LocalDate parseDate(String value) {
        if (value == null) {
            return null;
        }
        if (!BUSINESS_DATE_FORMAT.matcher(value).matches()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
    }

    /** 정수 입력이 계약의 허용 범위를 벗어나면 해당 필드의 오류를 반환한다. */
    private static void requireRange(String field, long value, long minimum, long maximum) {
        if (value < minimum || value > maximum) {
            throw new InvalidFieldException(field, FieldErrorCode.OUT_OF_RANGE,
                    "입력값이 허용 범위를 벗어났습니다.");
        }
    }
}