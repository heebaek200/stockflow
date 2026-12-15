package com.stockflow.stockflow.inventory.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.inventory.dto.StockReceiptRequest;
import com.stockflow.stockflow.inventory.dto.StockReceiptResponse;
import com.stockflow.stockflow.inventory.service.StockReceiptService;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 점포별 실입고 등록, 기간·품목별 목록 조회, 개별 상세 조회를 제공한다. */
@RestController
@RequiredArgsConstructor
@RequestMapping(path = "/api/stores/{storeId}/receipts", produces = MediaType.APPLICATION_JSON_VALUE)
public class StockReceiptApiController {
    private static final int MAX_PAGE = 21_474_836;
    private static final int MAX_SIZE = 100;
    private static final Pattern BUSINESS_DATE_FORMAT = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");
    private static final Pattern REQUEST_KEY_FORMAT =
            Pattern.compile("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");

    private final StockReceiptService receipts;

    /** 요청값을 검증하고, 생성한 입고 ID와 반영 직후 현재고를 HTTP 201로 반환한다. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<StockReceiptResponse.Created>> create(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @RequestHeader(name = "Idempotency-Key", required = false) String requestKey,
            @RequestBody StockReceiptRequest.Body request) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);

        // 시각과 모든 품목의 JSON 형식·범위 검사를 마친 뒤 등록 트랜잭션을 호출한다.
        StockReceiptResponse.Created created = receipts.create(principal, storeId, parseRequestKey(requestKey),
                request.validated());

        // 실제 HTTP 상태와 공통 응답 본문의 status를 같은 값으로 반환한다.
        return ResponseEntity.status(201).body(ApiResponse.success(201, created));
    }

    /** 기존 호출자의 헤더 생략은 허용하고 전달된 UUID를 한 가지 형식으로 정규화한다. */
    private static String parseRequestKey(String value) {
        if (value == null) {
            return null;
        }
        if (!REQUEST_KEY_FORMAT.matcher(value).matches()) {
            throw new InvalidFieldException("Idempotency-Key", FieldErrorCode.INVALID_FORMAT,
                    "실입고 요청 키는 UUID 형식이어야 합니다.");
        }
        return UUID.fromString(value).toString();
    }

    /** 한국 업무일과 품목 조건으로 입고 목록을 조회하고 전체 건수를 반환한다. */
    @GetMapping
    public ApiResponse<StockReceiptResponse.History> list(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @RequestParam(defaultValue = "0") long page,
            @RequestParam(defaultValue = "20") long size,
            @RequestParam(required = false) String fromDate,
            @RequestParam(required = false) String toDate,
            @RequestParam(required = false) Long itemId) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);

        // 공통 페이지 범위를 확인한 뒤 서비스가 사용하는 int로 변환한다.
        requireRange("page", page, 0, MAX_PAGE);
        requireRange("size", size, 1, MAX_SIZE);
        if (itemId != null) {
            requireRange("itemId", itemId, 1, Long.MAX_VALUE);
        }

        // 날짜 생략은 null로 전달하고, 입력된 한국 업무일의 UTC 조회 범위는 서비스가 계산한다.
        var history = receipts.list(principal, storeId, parseDate(fromDate), parseDate(toDate),
                itemId, (int) page, (int) size);
        return ApiResponse.success(200, history);
    }

    /** 점포에 속한 입고 한 건의 최초 수량과 현재 유효 수량을 반환한다. */
    @GetMapping("/{receiptId}")
    public ApiResponse<StockReceiptResponse.Detail> get(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @PathVariable long receiptId) {
        requireRange("storeId", storeId, 1, Long.MAX_VALUE);
        requireRange("receiptId", receiptId, 1, Long.MAX_VALUE);

        // 점포 ID와 입고 ID를 함께 전달해 서비스가 조회 권한과 입고 소속을 모두 검사한다.
        return ApiResponse.success(200, receipts.get(principal, storeId, receiptId));
    }

    /** 선택 날짜의 형식과 실제 달력 날짜를 검사한다. */
    private static LocalDate parseDate(String value) {
        if (value == null) {
            return null;
        }
        if (!BUSINESS_DATE_FORMAT.matcher(value).matches()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        try {
            // 형식은 맞지만 존재하지 않는 날짜도 같은 요청 형식 오류로 처리한다.
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
    }

    /** 정수로 해석됐지만 허용 범위를 벗어나면 필드 오류를 반환한다. */
    private static void requireRange(String field, long value, long minimum, long maximum) {
        if (value < minimum || value > maximum) {
            throw new InvalidFieldException(field, FieldErrorCode.OUT_OF_RANGE,
                    "입력값이 허용 범위를 벗어났습니다.");
        }
    }
}
