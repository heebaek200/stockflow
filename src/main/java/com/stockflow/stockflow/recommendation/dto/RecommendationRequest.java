package com.stockflow.stockflow.recommendation.dto;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import tools.jackson.databind.JsonNode;

/** 추천 산정 요청의 품목 ID와 한국 업무일을 검증한다. */
public record RecommendationRequest(long itemId, LocalDate expectedReceiptOn) {

    /** JSON 필드의 원래 타입과 값을 검사한 뒤 서비스에 넘길 요청을 만든다. */
    public static RecommendationRequest parse(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }

        JsonNode itemId = required(body, "itemId");
        if (!itemId.isIntegralNumber()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        if (!itemId.canConvertToLong() || itemId.longValue() < 1) {
            throw new InvalidFieldException("itemId", FieldErrorCode.OUT_OF_RANGE,
                    "양의 64비트 품목 ID를 입력해 주세요.");
        }

        JsonNode receiptOn = required(body, "expectedReceiptOn");
        if (!receiptOn.isString()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        return new RecommendationRequest(itemId.longValue(), parseDate(receiptOn.stringValue()));
    }

    /** 날짜 형식과 실재 여부를 모두 검사한다. */
    private static LocalDate parseDate(String value) {
        if (value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            try {
                return LocalDate.parse(value);
            } catch (DateTimeParseException exception) {
                throw invalidDate();
            }
        }
        throw invalidDate();
    }

    /** 생략하거나 null로 보낸 필수 필드를 같은 오류로 처리한다. */
    private static JsonNode required(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || value.isNull()) {
            throw new InvalidFieldException(field, FieldErrorCode.REQUIRED, "필드를 입력해 주세요.");
        }
        return value;
    }

    private static InvalidFieldException invalidDate() {
        return new InvalidFieldException("expectedReceiptOn", FieldErrorCode.INVALID_FORMAT,
                "실제 존재하는 날짜를 YYYY-MM-DD 형식으로 입력해 주세요.");
    }
}