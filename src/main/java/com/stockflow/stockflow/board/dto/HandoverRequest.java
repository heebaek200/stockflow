package com.stockflow.stockflow.board.dto;

import com.stockflow.stockflow._core.error.*;

import java.util.Set;

/**
 * 인수인계 말머리와 일반 텍스트를 공백 제거 후 코드 포인트 기준으로 검사한다.
 */
public final class HandoverRequest {
    private HandoverRequest() {
    }

    public record Post(String category, String title, String content) {
        public Post {
            category = text(category, "category", Integer.MAX_VALUE);
            if (!Set.of("GENERAL", "INVENTORY", "FACILITY", "CUSTOMER_SERVICE").contains(category))
                fail("category", FieldErrorCode.INVALID_VALUE);
            title = text(title, "title", 100);
            if (title.codePoints().anyMatch(c -> c == '\n' || c == '\r' || c == 0x85 || c == 0x2028 || c == 0x2029))
                fail("title", FieldErrorCode.INVALID_VALUE);
            content = text(content, "content", 5000);
        }
    }

    private static String text(String value, String field, int max) {
        if (value == null || value.strip().isEmpty()) fail(field, FieldErrorCode.REQUIRED);
        value = value.strip();
        if (value.codePointCount(0, value.length()) > max) fail(field, FieldErrorCode.OUT_OF_RANGE);
        return value;
    }

    private static void fail(String field, FieldErrorCode code) {
        throw new InvalidFieldException(field, code, "입력값을 확인해 주세요.");
    }
}
