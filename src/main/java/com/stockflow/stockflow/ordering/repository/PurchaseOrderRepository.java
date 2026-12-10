package com.stockflow.stockflow.ordering.repository;

import com.stockflow.stockflow.ordering.entity.PurchaseOrder;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 발주의 기본 저장 및 조회를 제공한다.
 */
public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {
    java.util.Optional<PurchaseOrder> findByIdAndStore_IdAndDeletedAtIsNull(long id, long storeId);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT o FROM PurchaseOrder o WHERE o.id = :id AND o.store.id = :storeId AND o.deletedAt IS NULL")
    java.util.Optional<PurchaseOrder> findLocked(long id, long storeId);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = "supplier")
    @org.springframework.data.jpa.repository.Query("""
            SELECT o FROM PurchaseOrder o WHERE o.store.id = :storeId AND o.deletedAt IS NULL
            AND (:fromDate IS NULL OR o.orderedOn >= :fromDate)
            AND (:toDate IS NULL OR o.orderedOn <= :toDate)
            AND (:itemId IS NULL OR EXISTS (SELECT l.id FROM PurchaseOrderLine l WHERE l.purchaseOrder = o AND l.item.id = :itemId))
            ORDER BY o.orderedOn DESC, o.id DESC
            """)
    org.springframework.data.domain.Page<PurchaseOrder> search(long storeId, java.time.LocalDate fromDate,
                                                               java.time.LocalDate toDate, Long itemId, org.springframework.data.domain.Pageable page);
}
