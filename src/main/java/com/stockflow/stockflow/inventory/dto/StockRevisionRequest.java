package com.stockflow.stockflow.inventory.dto;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import jakarta.validation.constraints.NotNull;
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

    /** JSON 타입을 보존하는 입고 상세 정정 요청이다. */
    public record ReceiptCorrectionBody(@NotNull JsonNode quantity, @NotNull JsonNode reason) {
        /**
         * 수량과 사유를 검증해 서비스에 전달할 값을 만든다.
         *
         * @return 양의 기준 단위 수량과 공백을 제거한 사유
         * @throws BusinessException JSON 필드 타입이 잘못된 경우
         * @throws InvalidFieldException 수량 또는 사유의 필수 조건이나 범위를 위반한 경우
         */
        public ReceiptCorrection validated() {
            return new ReceiptCorrection(integer(quantity, "quantity", 1), validatedReason(reason));
        }
    }

    /** JSON 타입을 보존하는 판매 정정 요청이다. */
    public record SaleCorrectionBody(@NotNull JsonNode quantity, @NotNull JsonNode amount,
                                     @NotNull JsonNode reason) {
        /**
         * 수량, 실제 판매 금액과 사유를 검증한다.
         *
         * @return 양의 수량, 0원 이상의 금액과 공백을 제거한 사유
         * @throws BusinessException JSON 필드 타입이 잘못된 경우
         * @throws InvalidFieldException 필드의 필수 조건이나 범위를 위반한 경우
         */
        public SaleCorrection validated() {
            return new SaleCorrection(integer(quantity, "quantity", 1),
                    integer(amount, "amount", 0), validatedReason(reason));
        }
    }

    /** 입고 전체 취소와 판매 취소에 공통으로 사용하는 요청이다. */
    public record CancellationBody(@NotNull JsonNode reason) {
        /**
         * 취소 사유의 타입과 길이를 검증한다.
         *
         * @return 공백을 제거한 취소 사유
         * @throws BusinessException 사유가 JSON 문자열이 아닌 경우
         * @throws InvalidFieldException 사유가 비었거나 허용 길이를 넘은 경우
         */
        public Cancellation validated() {
            return new Cancellation(validatedReason(reason));
        }
    }

    /** 사유는 문자열만 받고, 공백을 제거한 값을 감사 이력에 남긴다. */
    private static String validatedReason(JsonNode node) {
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
}
