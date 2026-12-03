package com.stockflow.stockflow.recommendation.repository;

import com.stockflow.stockflow.recommendation.entity.StoreSeason;
import org.springframework.data.jpa.repository.JpaRepository;

/** 점포 시즌의 기본 저장 및 조회를 제공한다. */
public interface StoreSeasonRepository extends JpaRepository<StoreSeason, Long> {
}
