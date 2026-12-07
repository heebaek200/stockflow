package com.stockflow.stockflow.inventory.dto;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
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
            Long value = nonNegativeInteger(quantity, "quantity");
            if (value == null) {
                throw new InvalidFieldException("quantity", FieldErrorCode.REQUIRED,
                        "초기 수량을 입력해 주세요.");
            }
            return value;
        }
    }

    /** 필드가 요청에 포함됐는지 확인한다. JSON null은 허용한다. */
    private static Long requiredNullableInteger(JsonNode value, String field) {
        if (value == null || value.isMissingNode()) {
            throw new InvalidFieldException(field, FieldErrorCode.REQUIRED,
                    "필드를 포함해 주세요. 값이 없으면 null을 지정할 수 있습니다.");
        }
        return nonNegativeInteger(value, field);
    }

    /** null을 허용하는 필드의 값이 있으면 음이 아닌 64비트 정수인지 검사한다. */
    private static Long nonNegativeInteger(JsonNode value, String field) {
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isIntegralNumber()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        if (!value.canConvertToLong() || value.longValue() < 0) {
            throw new InvalidFieldException(field, FieldErrorCode.OUT_OF_RANGE,
                    "0 이상인 64비트 정수를 입력해 주세요.");
        }
        return value.longValue();
    }
}