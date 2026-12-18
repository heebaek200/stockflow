package com.stockflow.stockflow.recommendation.dto;

import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow._core.validation.JsonInput;
import com.stockflow.stockflow._core.validation.RequestParameter;
import java.time.LocalDate;
import tools.jackson.databind.JsonNode;

/** 추천 산정 요청의 품목 ID와 한국 업무일을 검증한다. */
public record RecommendationRequest(long itemId, LocalDate expectedReceiptOn) {

    /** JSON 필드의 원래 타입과 값을 검사한 뒤 서비스에 넘길 요청을 만든다. */
    public static RecommendationRequest parse(JsonNode body) {
        JsonInput.object(body);
        JsonNode id = JsonInput.required(body.get("itemId"), "itemId", false, "필드를 입력해 주세요.");
        long itemId = JsonInput.integerInRange(id, "itemId", 1, Long.MAX_VALUE,
                "양의 64비트 품목 ID를 입력해 주세요.");

        // 자료형 오류와 실제 달력에 없는 날짜의 필드 오류를 구분한다.
        String receiptOn = JsonInput.requiredText(
                body.get("expectedReceiptOn"), "expectedReceiptOn", "필드를 입력해 주세요.");
        return new RecommendationRequest(itemId, RequestParameter.parseDate(receiptOn, RecommendationRequest::invalidDate));
    }

    private static InvalidFieldException invalidDate() {
        return new InvalidFieldException("expectedReceiptOn", FieldErrorCode.INVALID_FORMAT,
                "실제 존재하는 날짜를 YYYY-MM-DD 형식으로 입력해 주세요.");
    }
}
