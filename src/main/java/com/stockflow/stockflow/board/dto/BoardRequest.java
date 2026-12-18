package com.stockflow.stockflow.board.dto;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow._core.validation.JsonInput;
import com.stockflow.stockflow._core.validation.RequestParameter;
import java.util.List;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/** 입력을 일반 텍스트로 정규화하고 게시판 계약을 검증한다. */
public final class BoardRequest {

    private static final Set<String> CATEGORIES = Set.of("QUESTION", "INFO", "FREE");
    private static final Set<String> POST_FIELDS = Set.of("category", "title", "content");
    private static final Set<String> COMMENT_FIELDS = Set.of("content");

    private BoardRequest() {}

    /** 두 게시판 모두 원본 JSON의 모든 자료형을 확인한 뒤 필수값을 검사한다. */
    record PostFields(String category, String title, String content) {
        static PostFields parse(JsonNode body) {
            JsonInput.requireAllowedFields(body, POST_FIELDS);
            // 누락과 null은 생성자에서 REQUIRED로 처리하고 잘못된 타입은 먼저 거절한다.
            return new PostFields(JsonInput.optionalText(body.get("category")),
                    JsonInput.optionalText(body.get("title")), JsonInput.optionalText(body.get("content")));
        }
    }

    public record Post(String category, String title, String content) {
        public static Post from(JsonNode body) {
            PostFields fields = PostFields.parse(body);
            return new Post(fields.category(), fields.title(), fields.content());
        }

        public Post {
            category = validateCategory(category, CATEGORIES);
            title = validateTitle(title);
            content = text(content, "content", 5000);
        }
    }

    public record Comment(String content) {
        /** 댓글에는 본문 외의 필드를 허용하지 않는다. */
        public static Comment from(JsonNode body) {
            JsonInput.requireAllowedFields(body, COMMENT_FIELDS);
            return new Comment(JsonInput.optionalText(body.get("content")));
        }

        public Comment { content = text(content, "content", 500); }
    }

    public record Search(String title, String authorName) {
        public Search {
            title = optional(title, "title");
            authorName = optional(authorName, "authorName");
        }
        public boolean duplicated() { return title != null && authorName != null; }

        /** 제목과 작성자가 동시에 입력되면 두 오류를 요청 필드 순서대로 반환한다. */
        public static List<ApiResponse.FieldError> duplicateErrors() {
            String message = "검색 조건은 하나만 입력해 주세요.";
            return List.of(new ApiResponse.FieldError("title", FieldErrorCode.INVALID_VALUE, message),
                    new ApiResponse.FieldError("authorName", FieldErrorCode.INVALID_VALUE, message));
        }

        public String titlePattern() {
            return title == null ? null : "%" + title.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        }
    }
    public static long id(long value, String field) {
        RequestParameter.requirePositiveId(field, value, "입력값을 확인해 주세요.");
        return value;
    }
    private static String optional(String value, String field) {
        if (value == null || value.strip().isEmpty()) return null;
        return text(value, field, 100);
    }
    /** 게시판별 허용 목록을 적용해 다른 게시판의 말머리를 거절한다. */
    static String validateCategory(String value, Set<String> allowed) {
        String category = text(value, "category", Integer.MAX_VALUE);
        if (!allowed.contains(category)) fail("category", FieldErrorCode.INVALID_VALUE);
        return category;
    }

    /** 한 줄 제목에 포함될 수 없는 줄바꿈 문자를 검사한다. */
    static String validateTitle(String value) {
        String title = text(value, "title", 100);
        if (title.codePoints().anyMatch(c -> c == '\n' || c == '\r' || c == 0x85 || c == 0x2028 || c == 0x2029)) {
            fail("title", FieldErrorCode.INVALID_VALUE);
        }
        return title;
    }

    /** 앞뒤 공백을 제거하고 이모지 등 보조 문자를 코드 포인트 하나로 센다. */
    static String text(String value, String field, int max) {
        if (value == null || value.isBlank()) fail(field, FieldErrorCode.REQUIRED);
        value = value.strip();
        if (value.codePointCount(0, value.length()) > max) fail(field, FieldErrorCode.OUT_OF_RANGE);
        return value;
    }
    private static void fail(String field, FieldErrorCode code) {
        throw new InvalidFieldException(field, code, "입력값을 확인해 주세요.");
    }
}

