package com.stockflow.stockflow.inventory.dto;

import com.stockflow.stockflow._core.validation.JsonInput;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

import tools.jackson.databind.JsonNode;

/** 실입고 등록 요청의 JSON 타입과 필수값을 검사한다. */
public final class StockReceiptRequest {

    private StockReceiptRequest() {
    }

    public record Body(JsonNode receivedAt, JsonNode items) {

        /** 시각과 모든 품목을 검증한 뒤 서비스에 전달할 값을 만든다. */
        public Create validated() {
            Instant received = parseReceivedAt(receivedAt);
            return new Create(received, new QuantityCheck(items).validated());
        }
    }

    /** 입고 시각 없이도 등록과 동일한 품목 배열 검증을 수행한다. */
    public record QuantityCheck(JsonNode items) {
        public List<Line> validated() {
            // 품목 배열의 누락, null, 잘못된 JSON 자료형을 검사한다.
            JsonInput.requiredArray(items, "items", "입고 품목을 입력해 주세요.");
            if (items.isEmpty()) {
                throw new InvalidFieldException("items", FieldErrorCode.REQUIRED,
                        "입고 품목을 한 개 이상 입력해 주세요.");
            }

            List<Line> lines = new ArrayList<>();
            for (int index = 0; index < items.size(); index++) {
                // 각 배열 요소가 품목 정보를 담은 JSON 객체인지 검사한다.
                JsonNode item = JsonInput.object(items.get(index));

                // 서비스가 품목을 정렬해도 오류는 원래 요청 배열 위치를 가리킨다.
                String field = "items[" + index + "]";
                lines.add(new Line(index,
                        positiveInteger(item.get("itemId"), field + ".itemId"),
                        positiveInteger(item.get("quantity"), field + ".quantity")));
            }
            return List.copyOf(lines);
        }
    }

    /** 입력 검증을 마친 입고 시각과 품목 목록이다. */
    public record Create(Instant receivedAt, List<Line> items) {
    }

    /** 검증된 품목 한 건과 요청 배열에서의 위치다. */
    public record Line(int index, long itemId, long quantity) {

        /** 품목 중복 또는 소속 검증 오류에 사용할 요청 필드 경로다. */
        public String itemField() {
            return "items[" + index + "].itemId";
        }
    }

    /** 오프셋을 포함한 시각을 실제 입고 시점으로 변환한다. */
    private static Instant parseReceivedAt(JsonNode node) {
        // 필수 입력과 문자열 자료형 검사는 공통 모듈에서 처리한다.
        String receivedAt = JsonInput.requiredText(
                node, "receivedAt", "입고 시각을 입력해 주세요.");

        try {
            // 오프셋이 포함된 입고 시각을 실제 시점으로 변환한다.
            return OffsetDateTime.parse(receivedAt).toInstant();
        } catch (DateTimeParseException exception) {
            throw new InvalidFieldException("receivedAt", FieldErrorCode.INVALID_FORMAT,
                    "오프셋을 포함한 ISO 8601 시각을 입력해 주세요.");
        }
    }

    /** 실입고의 품목 ID와 수량은 양의 64비트 정수만 허용한다. */
    private static long positiveInteger(JsonNode node, String field) {

        // 배열 내부의 원래 필드 경로를 그대로 전달한다.
        JsonInput.required(node, field, false, "값을 입력해 주세요.");

        return JsonInput.integerInRange(node, field, 1, Long.MAX_VALUE,
                "양의 64비트 정수를 입력해 주세요.");
    }
}