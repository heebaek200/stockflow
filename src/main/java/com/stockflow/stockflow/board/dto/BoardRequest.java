package com.stockflow.stockflow.board.dto;

import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow.notification.dto.NotificationPageRequest;
import java.util.Set;

/** 입력을 일반 텍스트로 정규화하고 게시판 계약을 검증한다. */
public final class BoardRequest {
    private static final long MAX_PAGE = 21_474_836L;

    private BoardRequest() {}
    public record Post(String category, String title, String content) {
        public Post {
            category = text(category, "category", Integer.MAX_VALUE);
            if (!Set.of("QUESTION", "INFO", "FREE").contains(category))
                fail("category", FieldErrorCode.INVALID_VALUE);
            title = text(title, "title", 100);
            if (title.codePoints().anyMatch(c -> c == '\n' || c == '\r' || c == 0x85 || c == 0x2028 || c == 0x2029))
                fail("title", FieldErrorCode.INVALID_VALUE);
            content = text(content, "content", 5000);
        }
    }
    public record Comment(String content) {
        public Comment { content = text(content, "content", 500); }
    }
    public record Search(String title, String authorName) {
        public Search {
            title = optional(title, "title");
            authorName = optional(authorName, "authorName");
        }
        public boolean duplicated() { return title != null && authorName != null; }
        public String titlePattern() {
            return title == null ? null : "%" + title.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        }
    }
    public static long id(long value, String field) {
        if (value <= 0) fail(field, FieldErrorCode.OUT_OF_RANGE);
        return value;
    }
    public static NotificationPageRequest page(long page, long size) {
        if (page > MAX_PAGE) fail("page", FieldErrorCode.OUT_OF_RANGE);
        return new NotificationPageRequest(page, size);
    }
    public static long offset(NotificationPageRequest page) {
        return page.page() * page.size();
    }
    private static String optional(String value, String field) {
        if (value == null || value.strip().isEmpty()) return null;
        return text(value, field, 100);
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

