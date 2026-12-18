package com.stockflow.stockflow.board.dto;

import java.util.Set;
import tools.jackson.databind.JsonNode;

/**
 * 인수인계 말머리와 일반 텍스트를 공백 제거 후 코드 포인트 기준으로 검사한다.
 */
public final class HandoverRequest {
    private static final Set<String> CATEGORIES = Set.of("GENERAL", "INVENTORY", "FACILITY", "CUSTOMER_SERVICE");

    private HandoverRequest() {
    }

    public record Post(String category, String title, String content) {
        /** 공통 JSON 형식을 확인한 뒤 인수인계 전용 말머리를 적용한다. */
        public static Post from(JsonNode body) {
            BoardRequest.PostFields fields = BoardRequest.PostFields.parse(body);
            return new Post(fields.category(), fields.title(), fields.content());
        }

        public Post {
            category = BoardRequest.validateCategory(category, CATEGORIES);
            title = BoardRequest.validateTitle(title);
            content = BoardRequest.text(content, "content", 5000);
        }
    }
}
