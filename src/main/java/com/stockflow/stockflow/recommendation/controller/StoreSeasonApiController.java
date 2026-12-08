package com.stockflow.stockflow.recommendation.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.recommendation.service.StoreSeasonService;
import com.stockflow.stockflow.recommendation.service.StoreSeasonService.SeasonDraft;
import com.stockflow.stockflow.recommendation.service.StoreSeasonService.SeasonList;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.DateTimeException;
import java.time.MonthDay;
import java.util.ArrayList;
import java.util.List;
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

/** 점포 시즌 목록의 조회와 전체 교체 API를 제공한다. */
@RestController
@RequiredArgsConstructor
@RequestMapping(path = "/api/stores/{storeId}/settings/seasons", produces = MediaType.APPLICATION_JSON_VALUE)
public class StoreSeasonApiController {
    private final StoreSeasonService service;

    /** 소유 점주의 시즌 목록을 반환한다. */
    @GetMapping
    public ApiResponse<SeasonList> get(@AuthenticationPrincipal AccountPrincipal principal,
                                       @PathVariable long storeId) {
        validateStoreId(storeId);
        return ApiResponse.success(200, service.get(principal, storeId));
    }

    /** 검증된 새 목록으로 점포의 시즌 설정을 교체한다. */
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<SeasonList> replace(@AuthenticationPrincipal AccountPrincipal principal,
                                           @PathVariable long storeId,
                                           @Valid @RequestBody SeasonRequest request) {
        validateStoreId(storeId);
        return ApiResponse.success(200, service.replace(principal, storeId, request.toDrafts()));
    }

    private static void validateStoreId(long storeId) {
        if (storeId < 1) {
            throw new InvalidFieldException("storeId", FieldErrorCode.OUT_OF_RANGE,
                    "양의 점포 ID를 입력해 주세요.");
        }
    }

    /** 목록 전체를 입력받고 각 시즌의 이름과 월·일을 검증한다. */
    public record SeasonRequest(@NotNull List<@NotNull @Valid SeasonBody> seasons) {
        private List<SeasonDraft> toDrafts() {
            List<SeasonDraft> drafts = new ArrayList<>(seasons.size());
            for (int index = 0; index < seasons.size(); index++) {
                SeasonBody row = seasons.get(index);
                String field = "seasons[" + index + "].";
                String name = parseName(row.name(), field + "name");
                MonthDay start = parseDate(row.startMonth(), row.startDay(), field + "start");
                MonthDay end = parseDate(row.endMonth(), row.endDay(), field + "end");
                drafts.add(new SeasonDraft(name, start, end));
            }
            return drafts;
        }
    }

    /** Jackson이 숫자나 불리언을 문자열로 바꾸기 전에 원래 JSON 타입을 확인할 수 있게 받는다. */
    public record SeasonBody(JsonNode name,
                             JsonNode startMonth, JsonNode startDay,
                             JsonNode endMonth, JsonNode endDay) {}

    /** 문자열 타입을 확인한 뒤 이름의 필수값과 길이를 검증한다. */
    private static String parseName(JsonNode value, String field) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            throw new InvalidFieldException(field, FieldErrorCode.REQUIRED, "시즌 이름을 입력해 주세요.");
        }

        // 숫자 123과 불리언 true는 요청 형식 오류로 처리한다. 문자열 "123"은 허용한다.
        if (!value.isString()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }

        String name = value.stringValue();
        if (name.isBlank()) {
            throw new InvalidFieldException(field, FieldErrorCode.REQUIRED, "시즌 이름을 입력해 주세요.");
        }
        if (name.length() > 50) {
            throw new InvalidFieldException(field, FieldErrorCode.OUT_OF_RANGE,
                    "시즌 이름은 50자 이하여야 합니다.");
        }
        return name;
    }

    /** 월·일의 정수 범위와 실제 달력의 유효성을 검사한다. */
    private static MonthDay parseDate(JsonNode month, JsonNode day, String prefix) {
        int monthValue = parseInteger(month, prefix + "Month", 12);
        int dayValue = parseInteger(day, prefix + "Day", 31);
        try {
            return MonthDay.of(monthValue, dayValue);
        } catch (DateTimeException exception) {
            throw new InvalidFieldException(prefix + "Day", FieldErrorCode.INVALID_VALUE,
                    "해당 월에 존재하는 날짜를 입력해 주세요.");
        }
    }

    private static int parseInteger(JsonNode value, String field, int max) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            throw new InvalidFieldException(field, FieldErrorCode.REQUIRED, "월과 일을 입력해 주세요.");
        }
        if (!value.isIntegralNumber()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        if (!value.canConvertToInt() || value.intValue() < 1 || value.intValue() > max) {
            throw new InvalidFieldException(field, FieldErrorCode.OUT_OF_RANGE,
                    "월과 일의 범위를 확인해 주세요.");
        }
        return value.intValue();
    }
}