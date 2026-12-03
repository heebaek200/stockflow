package com.stockflow.stockflow.recommendation.repository;

import com.stockflow.stockflow.recommendation.entity.RecommendationSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;

/** 추천 이력의 기본 저장 및 조회를 제공한다. */
public interface RecommendationSnapshotRepository extends JpaRepository<RecommendationSnapshot, Long> {
}
