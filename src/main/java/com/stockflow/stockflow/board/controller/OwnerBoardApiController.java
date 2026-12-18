package com.stockflow.stockflow.board.controller;

import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.board.dto.*;
import com.stockflow.stockflow.board.service.OwnerBoardService;
import java.util.*;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

/** 점주 전체 게시판 글·댓글 API 9개를 제공한다. */
@RestController
@RequestMapping(path = "/api/owner-posts", produces = MediaType.APPLICATION_JSON_VALUE)
public class OwnerBoardApiController {
    private final OwnerBoardService board;
    public OwnerBoardApiController(OwnerBoardService board) { this.board = board; }

    @GetMapping
    public ResponseEntity<?> list(@AuthenticationPrincipal AccountPrincipal principal,
            @RequestParam(name = "page", defaultValue = PaginationRequest.DEFAULT_PAGE) String page,
            @RequestParam(name = "size", defaultValue = PaginationRequest.DEFAULT_SIZE) String size,
            @RequestParam(name = "title", required = false) String title,
            @RequestParam(name = "authorName", required = false) String authorName) {
        OwnerBoardService.requireOwner(principal);
        var search = new BoardRequest.Search(title, authorName);
        if (search.duplicated()) return ResponseEntity.badRequest().body(ApiResponse.failure(ErrorCode.VALIDATION_FAILED,
                List.of(new ApiResponse.FieldError("title", FieldErrorCode.INVALID_VALUE, "검색 조건은 하나만 입력해 주세요."),
                        new ApiResponse.FieldError("authorName", FieldErrorCode.INVALID_VALUE, "검색 조건은 하나만 입력해 주세요."))));
        return ResponseEntity.ok(ApiResponse.success(200, board.list(principal, new PaginationRequest(page, size), search)));
    }
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> create(@AuthenticationPrincipal AccountPrincipal p, @RequestBody JsonNode body) {
        OwnerBoardService.requireOwner(p);
        return ResponseEntity.status(201).body(ApiResponse.success(201, board.create(p, post(body))));
    }
    @GetMapping("/{postId}")
    public ApiResponse<?> detail(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("postId") long id) {
        return ApiResponse.success(200, board.detail(p, id));
    }
    @PutMapping(path = "/{postId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<?> edit(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("postId") long id, @RequestBody JsonNode body) {
        OwnerBoardService.requireOwner(p);
        return ApiResponse.success(200, board.edit(p, id, post(body)));
    }
    @DeleteMapping("/{postId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("postId") long id) {
        board.delete(p, id); return ResponseEntity.noContent().build();
    }
    @GetMapping("/{postId}/comments")
    public ApiResponse<?> comments(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("postId") long id,
            @RequestParam(name = "page", defaultValue = PaginationRequest.DEFAULT_PAGE) String page,
            @RequestParam(name = "size", defaultValue = PaginationRequest.DEFAULT_SIZE) String size) {
        OwnerBoardService.requireOwner(p);
        return ApiResponse.success(200, board.comments(p, id, new PaginationRequest(page, size)));
    }
    @PostMapping(path = "/{postId}/comments", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> addComment(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("postId") long id, @RequestBody JsonNode body) {
        OwnerBoardService.requireOwner(p);
        return ResponseEntity.status(201).body(ApiResponse.success(201, board.addComment(p, id, comment(body))));
    }
    @PutMapping(path = "/{postId}/comments/{commentId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<?> editComment(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("postId") long id,
            @PathVariable("commentId") long commentId, @RequestBody JsonNode body) {
        OwnerBoardService.requireOwner(p);
        return ApiResponse.success(200, board.editComment(p, id, commentId, comment(body)));
    }
    @DeleteMapping("/{postId}/comments/{commentId}")
    public ResponseEntity<Void> deleteComment(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("postId") long id,
            @PathVariable("commentId") long commentId) {
        board.deleteComment(p, id, commentId); return ResponseEntity.noContent().build();
    }
    private static BoardRequest.Post post(JsonNode body) {
        fields(body, Set.of("category", "title", "content"));
        return new BoardRequest.Post(string(body, "category"), string(body, "title"), string(body, "content"));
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

