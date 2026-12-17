package com.stockflow.stockflow.ordering.repository;

import com.stockflow.stockflow.ordering.entity.PurchaseOrderLine;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 발주 상세의 저장, 조회 및 월별 실제 발주량 집계를 담당한다.
 */
public interface PurchaseOrderLineRepository extends JpaRepository<PurchaseOrderLine, Long> {
    java.util.List<PurchaseOrderLine> findByPurchaseOrder_IdOrderByIdAsc(long orderId);

    /** 페이지에 포함된 상세와 품목을 한 번에 읽되 상세 입력 순서를 보존한다. */
    @org.springframework.data.jpa.repository.Query("SELECT l FROM PurchaseOrderLine l JOIN FETCH l.item WHERE l.purchaseOrder.id IN :orderIds ORDER BY l.purchaseOrder.id, l.id")
    java.util.List<PurchaseOrderLine> findPageLines(java.util.Collection<Long> orderIds);

    void deleteByPurchaseOrder_Id(long orderId);

    /**
     * 소유 점주의 점포와 품목에 해당하는 실제 발주량을 월별로 집계한다.
     * 논리 삭제된 발주는 제외하고 발주 당시 기준 단위별로 구분한다.
     */
    @Query("""
            SELECT YEAR(p.orderedOn) AS orderYear,
                   MONTH(p.orderedOn) AS orderMonth,
                   line.baseUnit AS unit,
                   SUM(CAST(line.quantity AS BigDecimal)) AS quantity
            FROM PurchaseOrderLine line
            JOIN line.purchaseOrder p
            WHERE p.store.owner.id = :ownerId
              AND p.store.id = :storeId
              AND line.item.id = :itemId
              AND line.item.store.id = :storeId
              AND p.deletedAt IS NULL
              AND p.orderedOn >= :fromDate
              AND p.orderedOn <= :toDate
            GROUP BY YEAR(p.orderedOn),
                     MONTH(p.orderedOn),
                     line.baseUnit
            ORDER BY YEAR(p.orderedOn), MONTH(p.orderedOn)
            """)
    List<MonthlyOrderQuantity> findMonthlyOrderQuantities(
            @Param("ownerId") long ownerId,
            @Param("storeId") long storeId,
            @Param("itemId") long itemId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);

    /** 월별 발주량 집계 결과에서 필요한 값만 조회한다. */
    interface MonthlyOrderQuantity {

        // 발주 업무일의 연도
        Integer getOrderYear();

        // 발주 업무일의 월
        Integer getOrderMonth();

        // 발주 당시 저장된 품목 기준 단위
        InventoryUnit getUnit();

        // 합산 과정에서 64비트 정수 범위를 초과할 수 있어 BigDecimal로 조회한다.
        BigDecimal getQuantity();
    }
}
