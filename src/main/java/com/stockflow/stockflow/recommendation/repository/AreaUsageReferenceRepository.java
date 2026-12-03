package com.stockflow.stockflow.recommendation.repository;

import com.stockflow.stockflow.recommendation.entity.AreaUsageReference;
import org.springframework.data.jpa.repository.JpaRepository;

/** 상권 비교 데이터의 기본 저장 및 조회를 제공한다. */
public interface AreaUsageReferenceRepository extends JpaRepository<AreaUsageReference, Long> {
}
