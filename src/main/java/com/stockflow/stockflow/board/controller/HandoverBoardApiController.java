package com.stockflow.stockflow.board.controller;

import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.board.dto.*;
import com.stockflow.stockflow.board.service.HandoverBoardService;

import java.util.*;

import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

/**
 * 점포 범위와 최신 인가를 확인하는 인수인계 글·댓글 API 9개를 제공한다.
 */
@RestController
@RequestMapping(path = "/api/stores/{storeId}/handover-posts", produces = MediaType.APPLICATION_JSON_VALUE)
public class HandoverBoardApiController {
    private final HandoverBoardService board;

    public HandoverBoardApiController(HandoverBoardService board) {
        this.board = board;
    }

    @GetMapping
    public ResponseEntity<?> list(@AuthenticationPrincipal AccountPrincipal principal, @PathVariable("storeId") long storeId,
                                  @RequestParam(name = "page", defaultValue = PaginationRequest.DEFAULT_PAGE) String page,
                                  @RequestParam(name = "size", defaultValue = PaginationRequest.DEFAULT_SIZE) String size,
                                  @RequestParam(name = "title", required = false) String title,
                                  @RequestParam(name = "authorName", required = false) String authorName) {
        return ResponseEntity.ok(ApiResponse.success(200, board.list(principal, storeId,
                () -> new PaginationRequest(page, size), () -> search(title, authorName))));
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> create(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("storeId") long storeId, @RequestBody JsonNode body) {
        return ResponseEntity.status(201).body(ApiResponse.success(201, board.create(p, storeId, () -> post(body))));
    }

    @GetMapping("/{postId}")
    public ApiResponse<?> detail(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("storeId") long storeId, @PathVariable("postId") long id) {
        return ApiResponse.success(200, board.detail(p, storeId, id));
    }

    @PutMapping(path = "/{postId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<?> edit(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("storeId") long storeId, @PathVariable("postId") long id, @RequestBody JsonNode body) {
        return ApiResponse.success(200, board.edit(p, storeId, id, () -> post(body)));
    }

    @DeleteMapping("/{postId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("storeId") long storeId, @PathVariable("postId") long id) {
        board.delete(p, storeId, id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{postId}/comments")
    public ApiResponse<?> comments(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("storeId") long storeId, @PathVariable("postId") long id,
                                   @RequestParam(name = "page", defaultValue = PaginationRequest.DEFAULT_PAGE) String page,
                                   @RequestParam(name = "size", defaultValue = PaginationRequest.DEFAULT_SIZE) String size) {
        return ApiResponse.success(200, board.comments(p, storeId, id, () -> new PaginationRequest(page, size)));
    }

    @PostMapping(path = "/{postId}/comments", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> addComment(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("storeId") long storeId, @PathVariable("postId") long id, @RequestBody JsonNode body) {
        return ResponseEntity.status(201).body(ApiResponse.success(201, board.addComment(p, storeId, id, () -> comment(body))));
    }

    @PutMapping(path = "/{postId}/comments/{commentId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<?> editComment(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("storeId") long storeId, @PathVariable("postId") long id,
                                      @PathVariable("commentId") long commentId, @RequestBody JsonNode body) {
        return ApiResponse.success(200, board.editComment(p, storeId, id, commentId, () -> comment(body)));
    }

    @DeleteMapping("/{postId}/comments/{commentId}")
    public ResponseEntity<Void> deleteComment(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("storeId") long storeId, @PathVariable("postId") long id,
                                              @PathVariable("commentId") long commentId) {
        board.deleteComment(p, storeId, id, commentId);
        return ResponseEntity.noContent().build();
    }

    /** 검색 조건 중복 오류는 기존처럼 두 필드를 함께 반환한다. */
    @ExceptionHandler(DuplicateSearch.class)
    public ResponseEntity<?> duplicateSearch(DuplicateSearch ignored) {
        return ResponseEntity.badRequest().body(ApiResponse.failure(ErrorCode.VALIDATION_FAILED,
                List.of(new ApiResponse.FieldError("title", FieldErrorCode.INVALID_VALUE, "검색 조건은 하나만 입력해 주세요."),
                        new ApiResponse.FieldError("authorName", FieldErrorCode.INVALID_VALUE, "검색 조건은 하나만 입력해 주세요."))));
    }

    private static BoardRequest.Search search(String title, String authorName) {
        var search = new BoardRequest.Search(title, authorName);
        if (search.duplicated()) throw new DuplicateSearch();
        return search;
    }

    private static final class DuplicateSearch extends RuntimeException {}

    private static HandoverRequest.Post post(JsonNode body) {
        fields(body, Set.of("category", "title", "content"));
        return new HandoverRequest.Post(string(body, "category"), string(body, "title"), string(body, "content"));
    }

    private static BoardRequest.Comment comment(JsonNode body) {
        fields(body, Set.of("content"));
        return new BoardRequest.Comment(string(body, "content"));
    }

    private static void fields(JsonNode body, Set<String> allowed) {
        if (body == null || !body.isObject() || !allowed.containsAll(body.propertyNames()))
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
    }

    private static String string(JsonNode body, String field) {
        JsonNode value = body.get(field);
        if (value == null || value.isNull()) return null;
        if (!value.isString()) throw new BusinessException(ErrorCode.INVALID_REQUEST);
        return value.stringValue();
    }
}

