package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.StockReceipt;
import org.springframework.data.jpa.repository.JpaRepository;

/** 실입고의 기본 저장 및 조회를 제공한다. */
public interface StockReceiptRepository extends JpaRepository<StockReceipt, Long> {
}
