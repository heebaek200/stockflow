package com.stockflow.stockflow.ordering.dto;

import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow.ordering.service.PurchaseService;
import com.stockflow.stockflow.ordering.service.PurchaseValidation;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import tools.jackson.databind.JsonNode;

/** 기존 실입고 요청과 같은 DTO 검증 방식으로 엄격한 JSON 계약을 유지한다. */
public final class PurchaseRequest {
    private PurchaseRequest() {}
    public record SupplierValues(String name, String contact) {}
    public record SupplierBody(JsonNode name, JsonNode contact) {
        /** 연락처 필드 누락과 명시적 null을 구별해 검증한다. */
        public SupplierValues validated() {
            return new SupplierValues(field(name, "name", 150, false), field(contact, "contact", 255, true));
        }
    }
    public record OrderBody(JsonNode supplierId, JsonNode orderedOn, JsonNode items) {
        /** 타입과 배열 경로를 검증한 뒤 서비스의 입력값을 반환한다. */
        public PurchaseService.OrderInput validated() { return orderInput(this); }
    }
    /** 필드 누락과 명시적 null을 구별하고 잘못된 JSON 타입을 거절한다. */
    private static String field(JsonNode node, String name, int max, boolean nullable) {
        if (node == null || (node.isNull() && !nullable)) {
            PurchaseValidation.fail(name, FieldErrorCode.REQUIRED);
        }
        if (node.isNull()) return null;
        if (!node.isString()) throw new BusinessException(ErrorCode.INVALID_REQUEST);
        String value = node.asString().trim();
        if (value.isEmpty() || value.length() > max) PurchaseValidation.fail(name, FieldErrorCode.OUT_OF_RANGE);
        return value;
    }

    private static Long integer(JsonNode node, String name) {
        if (node == null || node.isNull()) {
            PurchaseValidation.fail(name, FieldErrorCode.REQUIRED);
        }
        if (!node.isIntegralNumber()) throw new BusinessException(ErrorCode.INVALID_REQUEST);
        if (!node.canConvertToLong()) PurchaseValidation.fail(name, FieldErrorCode.OUT_OF_RANGE);
        return node.longValue();
    }

    private static PurchaseService.OrderInput orderInput(OrderBody body) {
        Long supplierId = integer(body.supplierId(), "supplierId");
        JsonNode date = body.orderedOn();
        if (date == null || date.isNull()) PurchaseValidation.fail("orderedOn", FieldErrorCode.REQUIRED);
        if (!date.isString() || !date.asString().matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        LocalDate orderedOn;
        try {
            orderedOn = LocalDate.parse(date.asString());
        } catch (DateTimeParseException exception) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        JsonNode list = body.items();
        if (list == null || list.isNull()) PurchaseValidation.fail("items", FieldErrorCode.REQUIRED);
        if (!list.isArray()) throw new BusinessException(ErrorCode.INVALID_REQUEST);
        ArrayList<PurchaseService.LineInput> items = new ArrayList<PurchaseService.LineInput>();
        for (int i = 0; i < list.size(); i++) {
            JsonNode item = list.get(i);
            if (!item.isObject()) throw new BusinessException(ErrorCode.INVALID_REQUEST);
            items.add(new PurchaseService.LineInput(integer(item.get("itemId"), "items[" + i + "].itemId"),
                    integer(item.get("quantity"), "items[" + i + "].quantity")));
        }
        return new PurchaseService.OrderInput(supplierId, orderedOn, items);
    }

}
