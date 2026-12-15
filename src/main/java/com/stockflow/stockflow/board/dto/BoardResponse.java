package com.stockflow.stockflow.board.dto;

import java.time.OffsetDateTime;
import java.util.List;

/** 계정 식별자 없이 현재 공개 이름과 본인 여부만 반환한다. */
public final class BoardResponse {
    private BoardResponse() {}
    public record Page<T>(List<T> items, long page, long size, long totalElements) {}
    public record Summary(long id, String authorName, boolean mine, OffsetDateTime createdAt, String category, String title) {}
    public record Post(long id, String authorName, boolean mine, OffsetDateTime createdAt, String category, String title, String content) {}
    public record Comment(long id, String authorName, boolean mine, OffsetDateTime createdAt, String content) {}
}

