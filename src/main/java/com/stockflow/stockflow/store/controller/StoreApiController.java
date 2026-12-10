package com.stockflow.stockflow.store.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.store.dto.StoreListResponse;
import com.stockflow.stockflow.store.dto.StoreOnboardingResponse;
import com.stockflow.stockflow.store.dto.StoreRequest;
import com.stockflow.stockflow.store.dto.StoreResponse;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.enums.OnboardingStepCode;
import com.stockflow.stockflow.store.service.StoreService;
import jakarta.validation.Valid;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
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
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectReader;

/** 점포 기본 정보와 첫 설정 진행 상태의 조회·등록·수정 API를 제공한다. */
@RestController
@RequestMapping(path = "/api/stores", produces = MediaType.APPLICATION_JSON_VALUE)
public class StoreApiController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_PAGE = Integer.MAX_VALUE / MAX_PAGE_SIZE;

    private final StoreService stores;
    private final ObjectReader stockAlertReader;

    public StoreApiController(StoreService stores, ObjectMapper mapper) {
        this.stores = stores;

        // 공통 매퍼를 바꾸지 않고 재고 알림 PUT에서 사용하는 읽기 설정에만 적용한다.
        this.stockAlertReader = mapper.readerFor(StockAlertRequest.class)
                .with(StreamReadFeature.STRICT_DUPLICATE_DETECTION);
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

    /** 점주 소유 점포의 첫 설정 체크리스트와 저장된 진행 상태를 조회한다. */
    @GetMapping("/{storeId}/onboarding")
    public ResponseEntity<ApiResponse<StoreOnboardingResponse>> getOnboarding(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId) {
        validateStoreId(storeId);
        return ResponseEntity.ok(ApiResponse.success(HttpStatus.OK.value(),
                stores.getOnboarding(principal, storeId)));
    }

    /** 점주가 확인한 추천 또는 알림 설정 단계를 완료 처리한다. */
    @PutMapping("/{storeId}/onboarding/{stepCode}/confirmation")
    public ResponseEntity<ApiResponse<StoreOnboardingResponse>> confirmOnboardingStep(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @PathVariable String stepCode) {
        validateStoreId(storeId);
        OnboardingStepCode confirmationCode = confirmationStepCode(stepCode);
        return ResponseEntity.ok(ApiResponse.success(HttpStatus.OK.value(),
                stores.confirmOnboardingStep(principal, storeId, confirmationCode)));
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

    /** 소유 점주의 재고 알림 채널과 발송 시각을 조회한다. */
    @GetMapping("/{storeId}/settings/stock-alerts")
    public ResponseEntity<ApiResponse<StockAlertResponse>> getStockAlerts(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId) {
        validateStoreId(storeId);
        return ResponseEntity.ok(ApiResponse.success(HttpStatus.OK.value(),
                StockAlertResponse.from(stores.get(principal, storeId))));
    }

    /** 헤더·이메일 설정과 일일 발송 시각을 함께 저장한다. */
    @PutMapping(path = "/{storeId}/settings/stock-alerts", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<StockAlertResponse>> updateStockAlerts(
            @AuthenticationPrincipal AccountPrincipal principal,
            @PathVariable long storeId,
            @RequestBody byte[] body) {
        // DTO로 변환되기 전 원문을 읽어, 중복 키가 마지막 값으로 덮이기 전에 거절한다.
        StockAlertRequest request = parseStockAlertRequest(body);
        validateStoreId(storeId);

        // 중복 검사와 필드별 검증을 모두 마친 뒤에만 저장한다.
        boolean headerEnabled = readBoolean(request.headerEnabled(), "headerEnabled");
        boolean emailEnabled = readBoolean(request.emailEnabled(), "emailEnabled");
        LocalTime dailySendAt = readDailySendAt(request.dailySendAt());
        Store updated = stores.updateStockAlerts(principal, storeId, headerEnabled, emailEnabled, dailySendAt);
        return ResponseEntity.ok(ApiResponse.success(HttpStatus.OK.value(), StockAlertResponse.from(updated)));
    }

    /** 알림 설정 요청을 읽고 중복 키와 해석할 수 없는 JSON을 형식 오류로 처리한다. */
    private StockAlertRequest parseStockAlertRequest(byte[] body) {
        StockAlertRequest request;
        try {
            request = stockAlertReader.readValue(body);
        } catch (JacksonException exception) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        if (request == null) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        return request;
    }

    /** 원래 JSON 타입을 확인할 수 있도록 각 필드를 JsonNode로 받는다. */
    public record StockAlertRequest(JsonNode headerEnabled, JsonNode emailEnabled, JsonNode dailySendAt) {}

    /** 채널 설정과 분 단위의 한국 업무 시각을 반환한다. */
    public record StockAlertResponse(boolean headerEnabled, boolean emailEnabled, String dailySendAt) {
        private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

        private static StockAlertResponse from(Store store) {
            return new StockAlertResponse(store.getStockHeaderEnabled(), store.getStockEmailEnabled(),
                    store.getStockAlertTime().format(TIME_FORMAT));
        }
    }

    /** JSON의 true와 false만 허용한다. */
    private static boolean readBoolean(JsonNode value, String field) {
        requireStockAlertField(value, field);
        if (!value.isBoolean()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        return value.booleanValue();
    }

    /** 00:00부터 23:59까지 두 자리 시·분을 가진 문자열만 허용한다. */
    private static LocalTime readDailySendAt(JsonNode value) {
        requireStockAlertField(value, "dailySendAt");
        if (!value.isString()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }

        String time = value.stringValue();
        // 9:00, 24:00, 초나 오프셋이 붙은 시각은 계약된 HH:mm 형식에서 벗어난다.
        if (!time.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]")) {
            throw new InvalidFieldException("dailySendAt", FieldErrorCode.INVALID_FORMAT,
                    "발송 시각을 HH:mm 형식으로 입력해 주세요.");
        }
        return LocalTime.parse(time);
    }

    /** 누락 또는 명시적 null인 필드는 필수 입력 오류로 처리한다. */
    private static void requireStockAlertField(JsonNode value, String field) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            throw new InvalidFieldException(field, FieldErrorCode.REQUIRED, "필드를 입력해 주세요.");
        }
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

    /** 첫 설정 확인 API에서 허용하는 두 단계 코드만 변환한다. */
    private static OnboardingStepCode confirmationStepCode(String stepCode) {
        return switch (stepCode) {
            case "REORDER_SETTINGS" -> OnboardingStepCode.REORDER_SETTINGS;
            case "ALERT_SETTINGS" -> OnboardingStepCode.ALERT_SETTINGS;
            default -> throw new InvalidFieldException("stepCode", FieldErrorCode.INVALID_VALUE,
                    "확인할 수 있는 단계 코드를 입력해 주세요.");
        };
    }
}
