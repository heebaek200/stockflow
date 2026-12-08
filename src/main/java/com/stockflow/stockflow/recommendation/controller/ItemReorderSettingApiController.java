package com.stockflow.stockflow.recommendation.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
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
        validateId(storeId, "storeId");
        validateId(itemId, "itemId");
        return ApiResponse.success(200, service.get(principal, storeId, itemId));
    }

    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<Settings> save(@AuthenticationPrincipal AccountPrincipal principal,
                                      @PathVariable long storeId, @PathVariable long itemId,
                                      @RequestBody byte[] request) {
        validateId(storeId, "storeId");
        validateId(itemId, "itemId");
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
        if (body == null || !body.isObject()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }

        short lookbackDays = integer(body, "lookbackDays", 1, Short.MAX_VALUE, false).shortValue();
        short coverageDays = integer(body, "coverageDays", 1, Short.MAX_VALUE, false).shortValue();
        Short leadTimeDays = nullableDays(body, "leadTimeDays", 0);
        Short shelfLifeDays = nullableDays(body, "shelfLifeDays", 1);
        ForecastBasis forecastBasis = enumValue(body, "forecastBasis", ForecastBasis.class);
        SafetyStockBasis safetyStockBasis = enumValue(body, "safetyStockBasis", SafetyStockBasis.class);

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

    // JSON 정수인지 확인하고, 필드별 허용 범위를 검사한다.
    private static Long integer(JsonNode body, String field, long min, long max, boolean nullable) {
        JsonNode node = requiredField(body, field, nullable);
        if (node.isNull()) {
            return null;
        }

        // "3" 같은 문자열이나 3.5 같은 소수는 정수로 바꾸지 않고 형식 오류로 처리한다.
        if (!node.isIntegralNumber()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }

        // long으로 표현할 수 없는 값도 변환 전에 거절한다.
        if (!node.canConvertToLong() || node.longValue() < min || node.longValue() > max) {
            throw new InvalidFieldException(field, FieldErrorCode.OUT_OF_RANGE,
                    "허용 범위의 정수를 입력해 주세요.");
        }
        return node.longValue();
    }

    // 안전재고 비율이 숫자인지 확인한 뒤 0~1 범위와 소수점 자릿수를 검사한다.
    private static BigDecimal rate(JsonNode body) {
        JsonNode node = requiredField(body, "safetyStockRate", false);
        if (!node.isNumber()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }

        // 25%는 0.25로 받으며, BigDecimal로 읽어 입력된 소수 값을 보존한다.
        BigDecimal rate = node.decimalValue();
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

    // 요청의 문자열을 지정한 열거형 값으로 변환한다. 등록된 코드만 허용한다.
    private static <E extends Enum<E>> E enumValue(JsonNode body, String field, Class<E> type) {
        JsonNode node = requiredField(body, field, false);
        if (!node.isTextual()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        try {
            return Enum.valueOf(type, node.stringValue());
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
    }

    // 필드 누락과 명시적 null을 구분한다. 명시적 null은 허용된 필드에서만 통과한다.
    private static JsonNode requiredField(JsonNode body, String field, boolean nullable) {
        JsonNode node = body.get(field);
        if (node == null || node.isMissingNode() || (!nullable && node.isNull())) {
            throw new InvalidFieldException(field, FieldErrorCode.REQUIRED, "필드를 입력해 주세요.");
        }
        return node;
    }

    // 점포 ID와 품목 ID는 경로에서 받은 뒤 1 이상인지 확인한다.
    private static void validateId(long id, String field) {
        if (id < 1) {
            throw new InvalidFieldException(field, FieldErrorCode.OUT_OF_RANGE,
                    "양의 ID를 입력해 주세요.");
        }
    }
}