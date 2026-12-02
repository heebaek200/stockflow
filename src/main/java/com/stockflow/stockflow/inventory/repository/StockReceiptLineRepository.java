package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.StockReceiptLine;
import org.springframework.data.jpa.repository.JpaRepository;

/** 실입고 상세의 기본 저장 및 조회를 제공한다. */
public interface StockReceiptLineRepository extends JpaRepository<StockReceiptLine, Long> {
}
