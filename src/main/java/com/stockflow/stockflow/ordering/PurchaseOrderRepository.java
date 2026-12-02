package com.stockflow.stockflow.ordering;

import org.springframework.data.jpa.repository.JpaRepository;

/** 발주의 기본 저장 및 조회를 제공한다. */
public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {
}
