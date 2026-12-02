package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.StockMovement;
import org.springframework.data.jpa.repository.JpaRepository;

/** 재고 변동의 기본 저장 및 조회를 제공한다. */
public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {
}
