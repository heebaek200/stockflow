package com.stockflow.stockflow.inventory.dto;

import static com.stockflow.stockflow._core.validation.JsonInput.integer;

import com.stockflow.stockflow._core.validation.JsonInput;
import tools.jackson.databind.JsonNode;

/** 판매와 출고 요청의 JSON 타입과 기준 단위 수량을 검사한다. */
public final class StockDeductionRequest {
    private StockDeductionRequest() {}

    /** 검증된 판매 품목, 기준 단위 수량, 실제 판매 금액이다. */
    public record Sale(long itemId, long quantity, long amount) {}

    /** 검증된 출고 품목, 기준 단위 수량, 폐기·분실 여부다. */
    public record Issue(long itemId, long quantity, boolean loss) {}

    /** 판매 수량 비교에는 품목과 입력 수량만 사용한다. */
    public record QuantityCheck(long itemId, long quantity) {}

    /** 판매 등록과 같은 양의 64비트 정수 검증을 적용한다. */
    public static QuantityCheck quantityCheck(JsonNode body) {
        JsonInput.object(body);
        return new QuantityCheck(
                integer(body.get("itemId"), "itemId", 1),
                integer(body.get("quantity"), "quantity", 1));
    }

    /** 판매 입력을 검증하고 금액 생략 또는 null을 0원으로 저장한다. */
    public static Sale sale(JsonNode body) {
        JsonInput.object(body);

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
        JsonInput.object(body);

        long itemId = integer(body.get("itemId"), "itemId", 1);
        long quantity = integer(body.get("quantity"), "quantity", 1);
        JsonNode loss = body.get("loss");

        // 필드 생략과 JSON null을 구분한다. 제공한 값은 true 또는 false여야 한다.
        return new Issue(itemId, quantity, loss != null && JsonInput.booleanValue(loss));
    }
}
