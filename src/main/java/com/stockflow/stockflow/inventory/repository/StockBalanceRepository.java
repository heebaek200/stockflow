package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.StockBalance;
import org.springframework.data.jpa.repository.JpaRepository;

/** 현재고의 기본 저장 및 조회를 제공한다. */
public interface StockBalanceRepository extends JpaRepository<StockBalance, Long> {
}
