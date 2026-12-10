package com.stockflow.stockflow.inventory.dto;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import tools.jackson.databind.JsonNode;

/** 실사 등록 요청의 JSON 타입과 정수 범위를 검사한다. */
public final class StocktakeRequest {
    private StocktakeRequest() {}

    /** 실사 대상과 실물 수량, 사용자가 수량을 세기 시작한 재고 버전이다. */
    public record Create(long itemId, long countedQuantity, long expectedVersion) {}

    /** 필수 필드를 검증하고 서비스에 전달할 값을 만든다. */
    public static Create create(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }

        // 실물 수량과 시작 버전은 0부터 허용하고, 품목 ID는 양수만 허용한다.
        return new Create(
                integer(body.get("itemId"), "itemId", 1),
                integer(body.get("countedQuantity"), "countedQuantity", 0),
                integer(body.get("expectedVersion"), "expectedVersion", 0));
    }

    /** 누락, JSON 타입 불일치, 허용 범위 초과를 구분한다. */
    private static long integer(JsonNode node, String field, long minimum) {
        if (node == null || node.isNull()) {
            throw new InvalidFieldException(field, FieldErrorCode.REQUIRED,
                    "값을 입력해 주세요.");
        }
        if (!node.isIntegralNumber()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        if (!node.canConvertToLong() || node.longValue() < minimum) {
            throw new InvalidFieldException(field, FieldErrorCode.OUT_OF_RANGE,
                    "허용 범위의 정수를 입력해 주세요.");
        }
        return node.longValue();
    }
}