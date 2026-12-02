package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.StoreUsageDay;
import org.springframework.data.jpa.repository.JpaRepository;

/** 일별 소비 입력 마감의 기본 저장 및 조회를 제공한다. */
public interface StoreUsageDayRepository extends JpaRepository<StoreUsageDay, Long> {
}
