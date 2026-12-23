package com.stockflow.stockflow.board.dto;

import com.stockflow.stockflow.account.security.AccountRole;

import java.time.OffsetDateTime;

/**
 * 계정 식별자를 노출하지 않고 작성자 정보와 삭제 가능 여부를 반환한다.
 */
public final class HandoverResponse {
    private HandoverResponse() {
    }

    public record Summary(long id, String authorName, AccountRole authorRole, boolean mine, boolean canDelete,
                          OffsetDateTime createdAt, String category, String title) {
    }

    public record Post(long id, String authorName, AccountRole authorRole, boolean mine, boolean canDelete,
                       OffsetDateTime createdAt, String category, String title, String content) {
    }

    public record Comment(long id, String authorName, AccountRole authorRole, boolean mine, boolean canDelete,
                          OffsetDateTime createdAt, String content) {
    }
}
