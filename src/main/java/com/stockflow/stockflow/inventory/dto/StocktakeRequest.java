package com.stockflow.stockflow.inventory.dto;

import static com.stockflow.stockflow._core.validation.JsonInput.integer;

import com.stockflow.stockflow._core.validation.JsonInput;
import tools.jackson.databind.JsonNode;

/** 실사 등록 요청의 JSON 타입과 정수 범위를 검사한다. */
public final class StocktakeRequest {
    private StocktakeRequest() {}

    /** 실사 대상과 실물 수량, 사용자가 수량을 세기 시작한 재고 버전이다. */
    public record Create(long itemId, long countedQuantity, long expectedVersion) {}

    /** 필수 필드를 검증하고 서비스에 전달할 값을 만든다. */
    public static Create create(JsonNode body) {
        JsonInput.object(body);

        // 실물 수량과 시작 버전은 0부터 허용하고, 품목 ID는 양수만 허용한다.
        return new Create(
                integer(body.get("itemId"), "itemId", 1),
                integer(body.get("countedQuantity"), "countedQuantity", 0),
                integer(body.get("expectedVersion"), "expectedVersion", 0));
    }
}
