package com.stockflow.stockflow.inventory.dto;

import com.stockflow.stockflow._core.validation.JsonInput;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.inventory.enums.ItemKind;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

/** 품목과 초기 재고 API의 요청값을 검증한다. */
public final class InventoryRequest {
    private InventoryRequest() {}

    public record ItemBody(@NotBlank @Size(max = 150) String name,
                           @NotNull InventoryUnit baseUnit,
                           @NotNull ItemKind itemKind,
                           JsonNode defaultSaleUnitPrice,
                           JsonNode shortageThreshold,
                           JsonNode overstockThreshold) {

        /** JSON 숫자가 정수인지 확인한 뒤 경고 기준의 순서를 검사한다. */
        public ItemValues validated() {
            Long price = requiredNullableInteger(defaultSaleUnitPrice, "defaultSaleUnitPrice");
            Long shortage = requiredNullableInteger(shortageThreshold, "shortageThreshold");
            Long overstock = requiredNullableInteger(overstockThreshold, "overstockThreshold");

            if (shortage != null && overstock != null && shortage > overstock) {
                throw new InvalidFieldException("shortageThreshold", FieldErrorCode.INVALID_VALUE,
                        "부족 기준은 과잉 기준 이하여야 합니다.");
            }
            return new ItemValues(name.trim(), baseUnit, itemKind, price, shortage, overstock);
        }
    }

    /** 형식과 범위 검사를 마친 품목 입력값이다. */
    public record ItemValues(String name, InventoryUnit baseUnit, ItemKind itemKind,
                             Long price, Long shortage, Long overstock) {}

    public record InitialStockBody(JsonNode quantity) {

        /** 초기 수량은 필수이며 0도 유효하다. */
        public long validatedQuantity() {
            // 초기 재고는 반드시 입력해야 하며 수량 0도 정상적으로 허용한다.
            JsonInput.required(quantity, "quantity", false,
                    "초기 수량을 입력해 주세요.");

            return nonNegativeInteger(quantity, "quantity");
        }
    }

    /** 필드 누락은 거절하고 명시적인 JSON null은 허용한다. */
    private static Long requiredNullableInteger(JsonNode value, String field) {

        // 판매 단가와 경고 기준은 필수 필드이지만 값은 비울 수 있다.
        JsonInput.required(value, field, true,
                "필드를 포함해 주세요. 값이 없으면 null을 지정할 수 있습니다.");

        // 명시적인 null은 기존 설정을 해제하는 의미로 전달한다.
        if (value.isNull()) {
            return null;
        }

        return nonNegativeInteger(value, field);
    }

    /** 품목 설정과 초기 재고에 사용하는 0 이상의 정수를 검사한다. */
    private static long nonNegativeInteger(JsonNode value, String field) {
        return JsonInput.integerInRange(value, field, 0, Long.MAX_VALUE,
                "0 이상인 64비트 정수를 입력해 주세요.");
    }
}