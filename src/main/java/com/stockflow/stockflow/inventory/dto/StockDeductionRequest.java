package com.stockflow.stockflow.inventory.dto;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import tools.jackson.databind.JsonNode;

/** 판매와 출고 요청의 JSON 타입과 기준 단위 수량을 검사한다. */
public final class StockDeductionRequest {
    private StockDeductionRequest() {}

    /** 검증된 판매 품목, 기준 단위 수량, 실제 판매 금액이다. */
    public record Sale(long itemId, long quantity, long amount) {}

    /** 검증된 출고 품목, 기준 단위 수량, 폐기·분실 여부다. */
    public record Issue(long itemId, long quantity, boolean loss) {}

    /** 판매 입력을 검증하고 금액 생략 또는 null을 0원으로 저장한다. */
    public static Sale sale(JsonNode body) {
        requireObject(body);

        long itemId = integer(body.get("itemId"), "itemId", 1);
        long quantity = integer(body.get("quantity"), "quantity", 1);
        JsonNode amount = body.get("amount");

        // 실제 금액이 비어 있으면 품목의 기본 판매 단가와 관계없이 0원을 사용한다.
        long actualAmount = amount == null || amount.isNull()
                ? 0 : integer(amount, "amount", 0);
        return new Sale(itemId, quantity, actualAmount);
    }

    /** 출고 입력을 검증하고 생략한 loss는 일반 소비 출고로 처리한다. */
    public static Issue issue(JsonNode body) {
        requireObject(body);

        long itemId = integer(body.get("itemId"), "itemId", 1);
        long quantity = integer(body.get("quantity"), "quantity", 1);
        JsonNode loss = body.get("loss");

        // 필드 생략과 JSON null을 구분한다. 제공한 값은 true 또는 false여야 한다.
        if (loss != null && !loss.isBoolean()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        return new Issue(itemId, quantity, loss != null && loss.booleanValue());
    }

    /** 배열이나 문자열을 판매·출고 요청 객체로 받지 않는다. */
    private static void requireObject(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
    }

    /** 누락, JSON 타입 불일치, 정수 범위 초과를 공통 API 오류에 맞춰 구분한다. */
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