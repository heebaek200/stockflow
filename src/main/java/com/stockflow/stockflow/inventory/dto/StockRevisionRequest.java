package com.stockflow.stockflow.inventory.dto;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import tools.jackson.databind.JsonNode;

/** 입고·판매 정정과 취소 요청을 검증한다. */
public final class StockRevisionRequest {
    private StockRevisionRequest() {}

    /** 입고 상세에 적용할 최종 유효 수량과 정정 사유다. */
    public record ReceiptCorrection(long quantity, String reason) {}

    /** 판매에 적용할 최종 유효 수량·실제 금액과 정정 사유다. */
    public record SaleCorrection(long quantity, long amount, String reason) {}

    /** 입고 전체 또는 판매 한 건에 적용할 취소 사유다. */
    public record Cancellation(String reason) {}

    /** 입고 수량은 기준 단위의 양수만 받는다. */
    public static ReceiptCorrection receiptCorrection(JsonNode body) {
        requireObject(body);
        return new ReceiptCorrection(integer(body.get("quantity"), "quantity", 1),
                reason(body.get("reason")));
    }

    /** 판매 수량은 양수이며 실제 판매 금액은 0원도 허용한다. */
    public static SaleCorrection saleCorrection(JsonNode body) {
        requireObject(body);
        return new SaleCorrection(integer(body.get("quantity"), "quantity", 1),
                integer(body.get("amount"), "amount", 0), reason(body.get("reason")));
    }

    /** 두 취소 API에서 같은 사유 검증을 사용한다. */
    public static Cancellation cancellation(JsonNode body) {
        requireObject(body);
        return new Cancellation(reason(body.get("reason")));
    }

    /** 사유는 문자열만 받고, 공백을 제거한 값을 감사 이력에 남긴다. */
    private static String reason(JsonNode node) {
        if (node == null || node.isNull()) {
            throw new InvalidFieldException("reason", FieldErrorCode.REQUIRED,
                    "정정·취소 사유를 입력해 주세요.");
        }
        if (!node.isString()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }

        String value = node.stringValue().strip();
        if (value.isEmpty()) {
            throw new InvalidFieldException("reason", FieldErrorCode.REQUIRED,
                    "정정·취소 사유를 입력해 주세요.");
        }

        // 이모지처럼 UTF-16 두 칸을 차지하는 문자도 한 글자로 세어 DB의 문자 길이와 맞춘다.
        if (value.codePointCount(0, value.length()) > 255) {
            throw new InvalidFieldException("reason", FieldErrorCode.OUT_OF_RANGE,
                    "정정·취소 사유는 255자 이하여야 합니다.");
        }
        return value;
    }

    /** 누락, JSON 타입 오류, 64비트 정수 범위 오류를 구분한다. */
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

    /** 요청 본문이 JSON 객체인지 확인한다. */
    private static void requireObject(JsonNode body) {
        if (body == null || !body.isObject()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
    }
}