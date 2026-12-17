package com.stockflow.stockflow.recommendation.dto;

import java.util.List;

/** 추천 산정 당시의 스냅샷 목록과 페이지 정보를 반환한다. */
public record RecommendationHistoryResponse(
        List<RecommendationResponse> items, // 저장된 추천 이력
        long page,                         // 현재 페이지 번호
        long size,                         // 페이지당 조회 건수
        long totalElements                 // 검색 조건에 해당하는 전체 건수
) {}