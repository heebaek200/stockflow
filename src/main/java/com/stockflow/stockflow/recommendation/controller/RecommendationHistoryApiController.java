package com.stockflow.stockflow.recommendation.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.recommendation.dto.OrderTrendResponse;
import com.stockflow.stockflow.recommendation.dto.RecommendationHistoryResponse;
import com.stockflow.stockflow.recommendation.dto.RecommendationHistoryResponse.Choices;
import com.stockflow.stockflow.recommendation.dto.RecommendationHistoryResponse.Entry;
import com.stockflow.stockflow.recommendation.service.OrderTrendService;
import com.stockflow.stockflow.recommendation.service.RecommendationHistoryService;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 점포별 추천 이력과 품목별 실제 발주 추세 조회 API를 제공한다. */
@RestController
@RequiredArgsConstructor
@RequestMapping(
        path = "/api/stores/{storeId}",
        produces = MediaType.APPLICATION_JSON_VALUE)
public class RecommendationHistoryApiController {


    // 한국 업무일은 YYYY-MM-DD 형식만 허용한다.
    private static final Pattern BUSINESS_DATE_FORMAT =
            Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");

    private final RecommendationHistoryService historyService;
    private final OrderTrendService orderTrendService;

    /** 추천 이력과 실제 발주 추세의 품목 검색 선택지를 조회한다. */
    @GetMapping("/recommendations/items")
    public ApiResponse<Choices> choices(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @RequestParam(defaultValue = "HISTORY") String purpose,
            @RequestParam(defaultValue = "") String keyword,
            @RequestParam(defaultValue = PaginationRequest.DEFAULT_PAGE) String page,
            @RequestParam(defaultValue = PaginationRequest.DEFAULT_SIZE) String size) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);
        if (!purpose.equals("HISTORY") && !purpose.equals("TREND")) {
            throw new InvalidFieldException("purpose", FieldErrorCode.INVALID_VALUE, "조회 목적을 확인해 주세요.");
        }
        if (keyword.length() > 150) {
            throw new InvalidFieldException("keyword", FieldErrorCode.OUT_OF_RANGE, "품목명은 150자까지 입력해 주세요.");
        }
        return ApiResponse.success(200, historyService.choices(
                principal, storeId, purpose.equals("TREND"), keyword.strip(), new PaginationRequest(page, size)));
    }

    /** 기간과 품목 조건에 해당하는 추천 이력 목록을 조회한다. */
    @GetMapping("/recommendations")
    public ApiResponse<RecommendationHistoryResponse> list(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @RequestParam(defaultValue = PaginationRequest.DEFAULT_PAGE) String page,
            @RequestParam(defaultValue = PaginationRequest.DEFAULT_SIZE) String size,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) Long itemId) {

        // 점포 ID와 공통 페이지 허용 범위를 검사한다.
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);
        var pagination = new PaginationRequest(page, size);

        // 품목 필터를 지정한 경우에만 양수 ID를 검사한다.
        if (itemId != null) {
            requireRange("itemId", itemId, 1, Long.MAX_VALUE);
        }

        // 날짜 형식을 검사한다.
        RecommendationHistoryResponse result = historyService.list(
                principal,
                storeId,
                parseDate(fromDate),
                parseDate(toDate),
                itemId,
                pagination);

        return ApiResponse.success(200, result);
    }

    /** 추천 산정 당시 저장된 계산 근거와 설명을 상세 조회한다. */
    @GetMapping("/recommendations/{recommendationId}")
    public ApiResponse<Entry> detail(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @PathVariable long recommendationId) {

        // 점포 ID와 추천 ID는 양의 64비트 정수만 허용한다.
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);
        requireRange("recommendationId", recommendationId, 1, Long.MAX_VALUE);

        // 점포 소유권과 추천 이력의 소속 여부는 서비스에서 확인한다.
        Entry result = historyService.detail(
                principal, storeId, recommendationId);

        return ApiResponse.success(200, result);
    }

    /** 선택한 품목의 한국 업무 월별 실제 발주량을 조회한다. */
    @GetMapping("/items/{itemId}/order-trend")
    public ApiResponse<OrderTrendResponse> orderTrend(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @PathVariable long itemId,
            @RequestParam(required = false) String fromMonth,
            @RequestParam(required = false) String toMonth) {

        // 조회 대상 점포와 품목의 식별자를 검사한다.
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);
        requireRange("itemId", itemId, 1, Long.MAX_VALUE);

        // 월 형식과 조회 기간 검증은 기존 공통 월 범위 로직을 사용한다.
        OrderTrendResponse result = orderTrendService.get(
                principal, storeId, itemId, fromMonth, toMonth);

        return ApiResponse.success(200, result);
    }

    /** 생략한 날짜는 조건 없이 처리하고 입력한 날짜의 형식과 실재 여부를 검사한다. */
    private static LocalDate parseDate(String value) {

        // 날짜 필터를 생략하면 해당 방향의 기간 제한을 적용하지 않는다.
        if (value == null) {
            return null;
        }

        // 연도 4자리, 월과 일 2자리 형식을 검사한다.
        if (!BUSINESS_DATE_FORMAT.matcher(value).matches()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }

        try {
            // 윤년을 포함하여 실제 달력에 존재하는 날짜인지 검사한다.
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
    }

    /** 정수 입력이 API 계약의 허용 범위를 벗어나면 해당 필드 오류를 반환한다. */
    private static void requireRange(
            String field,
            long value,
            long minimum,
            long maximum) {

        if (value < minimum || value > maximum) {
            throw new InvalidFieldException(
                    field,
                    FieldErrorCode.OUT_OF_RANGE,
                    "입력값이 허용 범위를 벗어났습니다.");
        }
    }
}
