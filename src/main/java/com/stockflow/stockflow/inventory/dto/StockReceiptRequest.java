package com.stockflow.stockflow.inventory.dto;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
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
    private StockReceiptRequest() {}

    public record Body(JsonNode receivedAt, JsonNode items) {

        /** 시각과 모든 품목을 검증한 뒤 서비스에 전달할 값을 만든다. */
        public Create validated() {
            Instant received = parseReceivedAt(receivedAt);
            if (items == null || items.isNull()) {
                throw new InvalidFieldException("items", FieldErrorCode.REQUIRED,
                        "입고 품목을 입력해 주세요.");
            }
            if (!items.isArray()) {
                throw new BusinessException(ErrorCode.INVALID_REQUEST);
            }
            if (items.isEmpty()) {
                throw new InvalidFieldException("items", FieldErrorCode.REQUIRED,
                        "입고 품목을 한 개 이상 입력해 주세요.");
            }

            List<Line> lines = new ArrayList<>();
            for (int index = 0; index < items.size(); index++) {
                JsonNode item = items.get(index);
                if (!item.isObject()) {
                    throw new BusinessException(ErrorCode.INVALID_REQUEST);
                }
                // 서비스가 품목을 정렬해도 오류는 원래 요청 배열 위치를 가리킨다.
                String field = "items[" + index + "]";
                lines.add(new Line(index,
                        positiveInteger(item.get("itemId"), field + ".itemId"),
                        positiveInteger(item.get("quantity"), field + ".quantity")));
            }
            return new Create(received, List.copyOf(lines));
        }
    }

    /** 입력 검증을 마친 입고 시각과 품목 목록이다. */
    public record Create(Instant receivedAt, List<Line> items) {}

    /** 검증된 품목 한 건과 요청 배열에서의 위치다. */
    public record Line(int index, long itemId, long quantity) {

        /** 품목 중복 또는 소속 검증 오류에 사용할 요청 필드 경로다. */
        public String itemField() {
            return "items[" + index + "].itemId";
        }
    }

    /** 오프셋을 포함한 시각을 실제 입고 시점으로 변환한다. */
    private static Instant parseReceivedAt(JsonNode node) {
        if (node == null || node.isNull()) {
            throw new InvalidFieldException("receivedAt", FieldErrorCode.REQUIRED,
                    "입고 시각을 입력해 주세요.");
        }
        if (!node.isTextual()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        try {
            return OffsetDateTime.parse(node.stringValue()).toInstant();
        } catch (DateTimeParseException exception) {
            throw new InvalidFieldException("receivedAt", FieldErrorCode.INVALID_FORMAT,
                    "오프셋을 포함한 ISO 8601 시각을 입력해 주세요.");
        }
    }

    /** 문자열과 소수 입력을 거절하고 양의 64비트 정수만 받는다. */
    private static long positiveInteger(JsonNode node, String field) {
        if (node == null || node.isNull()) {
            throw new InvalidFieldException(field, FieldErrorCode.REQUIRED,
                    "값을 입력해 주세요.");
        }
        if (!node.isIntegralNumber()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        if (!node.canConvertToLong() || node.longValue() < 1) {
            throw new InvalidFieldException(field, FieldErrorCode.OUT_OF_RANGE,
                    "양의 64비트 정수를 입력해 주세요.");
        }
        return node.longValue();
    }
}