package com.stockflow.stockflow.board.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.board.dto.BoardRequest;
import com.stockflow.stockflow.board.service.OwnerBoardService;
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
        BoardRequest.Search search = new BoardRequest.Search(title, authorName);
        if (search.duplicated()) return ResponseEntity.badRequest().body(ApiResponse.failure(ErrorCode.VALIDATION_FAILED,
                BoardRequest.Search.duplicateErrors()));
        return ResponseEntity.ok(ApiResponse.success(200, board.list(principal, new PaginationRequest(page, size), search)));
    }
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> create(@AuthenticationPrincipal AccountPrincipal p, @RequestBody JsonNode body) {
        OwnerBoardService.requireOwner(p);
        return ResponseEntity.status(201).body(ApiResponse.success(201, board.create(p, BoardRequest.Post.from(body))));
    }
    @GetMapping("/{postId}")
    public ApiResponse<?> detail(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("postId") long id) {
        return ApiResponse.success(200, board.detail(p, id));
    }
    @PutMapping(path = "/{postId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<?> edit(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("postId") long id, @RequestBody JsonNode body) {
        OwnerBoardService.requireOwner(p);
        return ApiResponse.success(200, board.edit(p, id, BoardRequest.Post.from(body)));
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
        return ResponseEntity.status(201).body(ApiResponse.success(201, board.addComment(p, id, BoardRequest.Comment.from(body))));
    }
    @PutMapping(path = "/{postId}/comments/{commentId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<?> editComment(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("postId") long id,
            @PathVariable("commentId") long commentId, @RequestBody JsonNode body) {
        OwnerBoardService.requireOwner(p);
        return ApiResponse.success(200, board.editComment(p, id, commentId, BoardRequest.Comment.from(body)));
    }
    @DeleteMapping("/{postId}/comments/{commentId}")
    public ResponseEntity<Void> deleteComment(@AuthenticationPrincipal AccountPrincipal p, @PathVariable("postId") long id,
            @PathVariable("commentId") long commentId) {
        board.deleteComment(p, id, commentId); return ResponseEntity.noContent().build();
    }
}

