package com.stockflow.stockflow.board;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.board.dto.BoardRequest;
import com.stockflow.stockflow.board.dto.HandoverRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 게시판별 말머리와 공통 글·댓글 입력 계약을 검증한다. */
class BoardRequestTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void keepsCategoriesSeparate() {
        JsonNode owner = JSON.readTree("""
                {"category":" FREE ","title":" 제목 ","content":" 본문 "}
                """);
        JsonNode handover = JSON.readTree("""
                {"category":" INVENTORY ","title":" 제목 ","content":" 본문 "}
                """);
        assertThat(BoardRequest.Post.from(owner)).isEqualTo(new BoardRequest.Post("FREE", "제목", "본문"));
        assertThat(HandoverRequest.Post.from(handover))
                .isEqualTo(new HandoverRequest.Post("INVENTORY", "제목", "본문"));
        fieldError(() -> BoardRequest.Post.from(handover), "category", FieldErrorCode.INVALID_VALUE);
        fieldError(() -> HandoverRequest.Post.from(owner), "category", FieldErrorCode.INVALID_VALUE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "null", "{\"authorId\":1}", "{\"content\":false}", "{\"title\":123}"})
    void rejectsInvalidShapeOrTypeBeforeMissingCategory(String input) {
        // 말머리도 누락됐지만 JSON 형식 오류가 우선이다.
        JsonNode body = JSON.readTree(input);
        assertThat(assertThrows(BusinessException.class, () -> BoardRequest.Post.from(body)).code())
                .isEqualTo(ErrorCode.INVALID_REQUEST);
        assertThat(assertThrows(BusinessException.class, () -> HandoverRequest.Post.from(body)).code())
                .isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"content\":null}", "{\"content\":\"   \"}"})
    void requiresCommentContent(String input) {
        fieldError(() -> BoardRequest.Comment.from(JSON.readTree(input)), "content", FieldErrorCode.REQUIRED);
    }

    @Test
    void rejectsExtraCommentField() {
        JsonNode body = JSON.readTree("""
                {"content":"본문","title":"댓글 제목"}
                """);
        assertThat(assertThrows(BusinessException.class, () -> BoardRequest.Comment.from(body)).code())
                .isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    @Test
    void countsUnicodeCodePointsAfterStripping() {
        String title = "🍵".repeat(100);
        String content = "🍵".repeat(5000);
        assertThat(new BoardRequest.Post("INFO", " " + title, content).title()).isEqualTo(title);
        assertThat(new HandoverRequest.Post("GENERAL", title, content + " ").content()).isEqualTo(content);
        assertThat(new BoardRequest.Comment("🍵".repeat(500)).content()).isEqualTo("🍵".repeat(500));
        fieldError(() -> new BoardRequest.Post("INFO", title + "가", content), "title", FieldErrorCode.OUT_OF_RANGE);
        fieldError(() -> new HandoverRequest.Post("GENERAL", title, content + "나"),
                "content", FieldErrorCode.OUT_OF_RANGE);
        fieldError(() -> new BoardRequest.Comment("🍵".repeat(501)), "content", FieldErrorCode.OUT_OF_RANGE);
    }

    @ParameterizedTest
    @ValueSource(ints = {10, 13, 0x85, 0x2028, 0x2029})
    void rejectsLineBreakInTitle(int separator) {
        String title = "첫" + Character.toString(separator) + "줄";
        fieldError(() -> new HandoverRequest.Post("GENERAL", title, "본문"), "title", FieldErrorCode.INVALID_VALUE);
    }

    @Test
    void keepsBothSearchErrorsAndEscapesWildcards() {
        BoardRequest.Search search = new BoardRequest.Search(" %_! ", " ");
        assertThat(search.duplicated()).isFalse();
        assertThat(search.titlePattern()).isEqualTo("%!%!_!!%");
        assertThat(new BoardRequest.Search("제목", "작성자").duplicated()).isTrue();
        assertThat(BoardRequest.Search.duplicateErrors()).extracting(ApiResponse.FieldError::field)
                .containsExactly("title", "authorName");
    }

    private static void fieldError(Executable action, String field, FieldErrorCode code) {
        InvalidFieldException failure = assertThrows(InvalidFieldException.class, action);
        assertThat(failure.error().field()).isEqualTo(field);
        assertThat(failure.error().code()).isEqualTo(code);
    }
}
