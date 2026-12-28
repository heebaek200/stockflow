package com.stockflow.stockflow.board.dto;

import com.stockflow.stockflow.account.security.AccountRole;

import java.time.OffsetDateTime;

/**
 * 계정 식별자를 노출하지 않고 작성자 역할·이름·본인 여부를 반환한다.
 */
public final class HandoverResponse {
    private HandoverResponse() {
    }

    public record Summary(long id, String authorName, AccountRole authorRole, boolean mine,
                          OffsetDateTime createdAt, String category, String title,long translationSourceVersion) {
    }

    public record Post(long id, String authorName, AccountRole authorRole, boolean mine,
                       OffsetDateTime createdAt, String category, String title, String content,long translationSourceVersion) {
    }

    public record Comment(long id, String authorName, AccountRole authorRole, boolean mine,
                          OffsetDateTime createdAt, String content,long translationSourceVersion) {
    }
}
