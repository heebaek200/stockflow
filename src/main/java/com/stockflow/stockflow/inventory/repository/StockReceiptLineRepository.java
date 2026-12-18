package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.StockMovement;
import com.stockflow.stockflow.inventory.entity.StockReceiptLine;
import com.stockflow.stockflow.inventory.enums.MovementType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** 실입고 상세의 기본 저장 및 조회를 제공한다. */
public interface StockReceiptLineRepository extends JpaRepository<StockReceiptLine, Long> {

    /** 현재 페이지에 포함된 입고의 상세를 한 번에 읽는다. */
    List<StockReceiptLine> findByStockReceipt_IdInOrderByIdAsc(List<Long> receiptIds);

    /** 입고 상세의 최초 변동을 참조하는 정정·취소 행을 반영 순서대로 조회한다. */
    @Query("""
        select m from StockMovement m
        join fetch m.revisesMovement original
        where original.receiptLine.id in :lineIds
          and original.movementType = :originalType
          and m.movementType in :revisionTypes
        order by m.balanceVersion asc
        """)
    List<StockMovement> findRevisions(@Param("lineIds") List<Long> lineIds,
                                      @Param("originalType") MovementType originalType,
                                      @Param("revisionTypes") List<MovementType> revisionTypes);

    /**
     * 경로에 지정한 입고에 실제로 속한 상세만 조회한다.
     *
     * @param lineId 원본 입고 상세 ID
     * @param receiptId 상세가 속해야 할 원본 입고 ID
     * @return 해당 입고에 속한 상세 또는 빈 결과
     */
    Optional<StockReceiptLine> findByIdAndStockReceipt_Id(long lineId, long receiptId);

    /**
     * 발주 추천에 사용할 점포·품목별 유효 실입고 횟수를 조회한다.
     *
     * 같은 원본 입고 ID는 한 번만 집계한다.
     * 수량 정정은 기존 입고 횟수를 유지하고,
     * 원본 입고 변동을 참조하는 전체 취소가 있으면 제외한다.
     */
    @Query("""
        SELECT COUNT(DISTINCT receipt.id)
        FROM StockReceiptLine line
        JOIN line.stockReceipt receipt
        WHERE receipt.store.id = :storeId
          AND line.item.id = :itemId
          AND NOT EXISTS (
              SELECT cancellation.id
              FROM StockMovement cancellation
              JOIN cancellation.revisesMovement original
              WHERE original.receiptLine.id = line.id
                AND original.movementType =
                    com.stockflow.stockflow.inventory.enums.MovementType.RECEIPT
                AND cancellation.movementType =
                    com.stockflow.stockflow.inventory.enums.MovementType.CANCELLATION
          )
        """)
    long countOriginalReceipts(
            @Param("storeId") long storeId,
            @Param("itemId") long itemId);
}
