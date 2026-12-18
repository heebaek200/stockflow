package com.stockflow.stockflow.ordering.dto;

import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.validation.JsonInput;
import com.stockflow.stockflow._core.validation.RequestParameter;
import com.stockflow.stockflow.ordering.service.PurchaseService;
import com.stockflow.stockflow.ordering.service.PurchaseValidation;
import java.time.LocalDate;
import java.util.ArrayList;
import tools.jackson.databind.JsonNode;

/** 거래처와 발주 요청의 JSON 자료형과 필수 필드를 검사한다. */
public final class PurchaseRequest {
    private static final String INPUT_ERROR = "입력값을 확인해 주세요.";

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
    /** 거래처 이름과 연락처는 앞뒤 공백을 제거한 뒤 길이를 검사한다. */
    private static String field(JsonNode node, String name, int max, boolean nullable) {
        String text = JsonInput.requiredText(node, name, nullable, INPUT_ERROR);
        if (text == null) return null;
        String value = text.trim();
        if (value.isEmpty() || value.length() > max) PurchaseValidation.fail(name, FieldErrorCode.OUT_OF_RANGE);
        return value;
    }

    /** 정수 변환 가능 여부만 확인한다. 양수와 중복 검사는 기존 서비스 순서를 유지한다. */
    private static long integer(JsonNode node, String name) {
        JsonInput.required(node, name, false, INPUT_ERROR);
        return JsonInput.integerInRange(node, name, Long.MIN_VALUE, Long.MAX_VALUE, INPUT_ERROR);
    }

    /** 거래처, 발주일, 품목 순서로 요청을 해석해 최초 오류의 위치를 유지한다. */
    private static PurchaseService.OrderInput orderInput(OrderBody body) {
        Long supplierId = integer(body.supplierId(), "supplierId");
        // 발주일은 생략할 수 없으므로 필수 문자열 검사 후 날짜를 변환한다.
        String date = JsonInput.requiredText(body.orderedOn(), "orderedOn", INPUT_ERROR);
        LocalDate orderedOn = RequestParameter.parseDate(date);
        JsonNode list = JsonInput.requiredArray(body.items(), "items", INPUT_ERROR);
        ArrayList<PurchaseService.LineInput> items = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            // 입력 순서대로 검사해 실패한 행과 필드명을 그대로 반환한다.
            JsonNode item = JsonInput.object(list.get(i));
            String path = "items[" + i + "].";
            items.add(new PurchaseService.LineInput(integer(item.get("itemId"), path + "itemId"),
                    integer(item.get("quantity"), path + "quantity")));
        }
        return new PurchaseService.OrderInput(supplierId, orderedOn, items);
    }

}
