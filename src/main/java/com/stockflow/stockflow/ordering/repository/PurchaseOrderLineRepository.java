package com.stockflow.stockflow.ordering.repository;

import com.stockflow.stockflow.ordering.entity.PurchaseOrderLine;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 발주 상세의 기본 저장 및 조회를 제공한다.
 */
public interface PurchaseOrderLineRepository extends JpaRepository<PurchaseOrderLine, Long> {
    java.util.List<PurchaseOrderLine> findByPurchaseOrder_IdOrderByIdAsc(long orderId);

    void deleteByPurchaseOrder_Id(long orderId);
}
