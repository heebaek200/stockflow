package com.stockflow.stockflow.ordering;

import org.springframework.data.jpa.repository.JpaRepository;

/** 발주 상세의 기본 저장 및 조회를 제공한다. */
public interface PurchaseOrderLineRepository extends JpaRepository<PurchaseOrderLine, Long> {
}
