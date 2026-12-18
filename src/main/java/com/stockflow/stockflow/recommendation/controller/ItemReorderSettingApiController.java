package com.stockflow.stockflow.recommendation.controller;

import static com.stockflow.stockflow._core.validation.RequestParameter.requirePositiveId;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow._core.validation.JsonInput;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.recommendation.enums.ForecastBasis;
import com.stockflow.stockflow.recommendation.enums.SafetyStockBasis;
import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService;
import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService.Settings;
import java.math.BigDecimal;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.cfg.JsonNodeFeature;

/** 품목의 발주 추천 설정 조회와 저장 API를 제공한다. */
@RestController
@RequestMapping(path = "/api/stores/{storeId}/items/{itemId}/reorder-settings",
        produces = MediaType.APPLICATION_JSON_VALUE)
public class ItemReorderSettingApiController {
    private final ItemReorderSettingService service;
    private final ObjectReader settingsReader;

    public ItemReorderSettingApiController(ItemReorderSettingService service, ObjectMapper mapper) {
        this.service = service;
        // 비율을 부동소수점으로 반올림하기 전에 원래 소수점 자릿수를 검증한다.
        this.settingsReader = mapper.readerFor(JsonNode.class)
                .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .without(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES);
    }

    @GetMapping
    public ApiResponse<Settings> get(@AuthenticationPrincipal AccountPrincipal principal,
                                     @PathVariable long storeId, @PathVariable long itemId) {
        // 점포와 품목 식별자는 양의 정수만 허용한다.
        requirePositiveId("storeId", storeId);
        requirePositiveId("itemId", itemId);
        return ApiResponse.success(200, service.get(principal, storeId, itemId));
    }

    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<Settings> save(@AuthenticationPrincipal AccountPrincipal principal,
                                      @PathVariable long storeId, @PathVariable long itemId,
                                      @RequestBody byte[] request) {
        // 본문을 해석하기 전에 경로의 점포와 품목 ID를 검사한다.
        requirePositiveId("storeId", storeId);
        requirePositiveId("itemId", itemId);
        return ApiResponse.success(200, service.save(principal, storeId, itemId, parseSettings(request)));
    }

    /** 필드별 타입·범위와 안전재고 기준에 따른 필수 조건을 검사한다. */
    private Settings parseSettings(byte[] request) {
        JsonNode body;
        try {
            body = settingsReader.readTree(request);
        } catch (JacksonException exception) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        // 요청 본문은 JSON 객체만 허용한다.
        JsonInput.object(body);

        short lookbackDays = integer(body, "lookbackDays", 1, Short.MAX_VALUE, false).shortValue();
        short coverageDays = integer(body, "coverageDays", 1, Short.MAX_VALUE, false).shortValue();
        Short leadTimeDays = nullableDays(body, "leadTimeDays", 0);
        Short shelfLifeDays = nullableDays(body, "shelfLifeDays", 1);
        // 수요 예측 기준과 안전재고 산정 기준은 등록된 Enum만 허용한다.
        ForecastBasis forecastBasis = JsonInput.requiredEnum(
                body.get("forecastBasis"), "forecastBasis",
                ForecastBasis.class, "필드를 입력해 주세요.");

        SafetyStockBasis safetyStockBasis = JsonInput.requiredEnum(
                body.get("safetyStockBasis"), "safetyStockBasis",
                SafetyStockBasis.class, "필드를 입력해 주세요.");

        // 납품 기간 중 예상 소비량으로 안전재고를 계산하려면 납품 소요 일수가 필요하다.
        if (safetyStockBasis == SafetyStockBasis.LEAD_TIME_CONSUMPTION_PERCENT && leadTimeDays == null) {
            throw new InvalidFieldException("leadTimeDays", FieldErrorCode.REQUIRED,
                    "납품 소요량을 기준으로 선택하면 납품 소요 일수를 입력해 주세요.");
        }

        // 검증된 값을 설정 객체로 묶는다. 최소 주문량과 발주 단위는 1 이상이어야 한다.
        return new Settings(lookbackDays, coverageDays, leadTimeDays, shelfLifeDays, forecastBasis,
                safetyStockBasis, rate(body),
                integer(body, "minimumOrderQuantity", 1, Long.MAX_VALUE, false),
                integer(body, "orderMultiple", 1, Long.MAX_VALUE, false));
    }

    // 명시적 null은 유지하고, 값이 있으면 범위 검사를 마친 뒤 Short로 변환한다.
    private static Short nullableDays(JsonNode body, String field, int min) {
        Long value = integer(body, field, min, Short.MAX_VALUE, true);
        return value == null ? null : value.shortValue();
    }

    /** 추천 설정의 필수 필드와 null 허용 여부 및 정수 범위를 검사한다. */
    private static Long integer(
            JsonNode body, String field, long min, long max, boolean nullable) {

        // 필드 누락은 거절하고 지정된 필드만 명시적 null을 허용한다.
        JsonNode node = JsonInput.required(
                body.get(field), field, nullable, "필드를 입력해 주세요.");

        if (node.isNull()) {
            return null;
        }

        // 날짜는 Short 범위, 주문 수량은 Long 범위로 검사한다.
        return JsonInput.integerInRange(
                node, field, min, max, "허용 범위의 정수를 입력해 주세요.");
    }

    // 안전재고 비율이 숫자인지 확인한 뒤 0~1 범위와 소수점 자릿수를 검사한다.
    private static BigDecimal rate(JsonNode body) {
        // 필수 입력과 JSON 숫자 자료형 검사는 공통 모듈에서 처리한다.
        BigDecimal rate = JsonInput.requiredDecimal(
                body.get("safetyStockRate"), "safetyStockRate", "필드를 입력해 주세요.");

        // 안전재고 비율은 0~1 범위만 허용한다.
        if (rate.signum() < 0 || rate.compareTo(BigDecimal.ONE) > 0) {
            throw new InvalidFieldException("safetyStockRate", FieldErrorCode.OUT_OF_RANGE,
                    "안전재고 비율은 0 이상 1 이하여야 합니다.");
        }

        // DB의 소수점 네 자리 제약을 저장 전에 검사해 값이 반올림되는 것을 막는다.
        if (rate.scale() > 4) {
            throw new InvalidFieldException("safetyStockRate", FieldErrorCode.INVALID_VALUE,
                    "소수점 아래 네 자리까지 입력해 주세요.");
        }
        return rate;
    }
}
