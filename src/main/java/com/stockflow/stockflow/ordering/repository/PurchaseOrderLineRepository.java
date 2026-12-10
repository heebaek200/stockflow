package com.stockflow.stockflow.ordering.repository;

import com.stockflow.stockflow.ordering.entity.PurchaseOrderLine;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 발주 상세의 기본 저장 및 조회를 제공한다.
 */
public interface PurchaseOrderLineRepository extends JpaRepository<PurchaseOrderLine, Long> {
    java.util.List<PurchaseOrderLine> findByPurchaseOrder_IdOrderByIdAsc(long orderId);

    /** 페이지에 포함된 상세와 품목을 한 번에 읽되 상세 입력 순서를 보존한다. */
    @org.springframework.data.jpa.repository.Query("SELECT l FROM PurchaseOrderLine l JOIN FETCH l.item WHERE l.purchaseOrder.id IN :orderIds ORDER BY l.purchaseOrder.id, l.id")
    java.util.List<PurchaseOrderLine> findPageLines(java.util.Collection<Long> orderIds);

    void deleteByPurchaseOrder_Id(long orderId);
}
