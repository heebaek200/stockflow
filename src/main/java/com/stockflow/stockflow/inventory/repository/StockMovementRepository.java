package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.StockMovement;
import com.stockflow.stockflow.inventory.enums.MovementType;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** 재고 변동의 기본 저장 및 조회를 제공한다. */
public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {
    /** 이상 수량 판정에 필요한 품목 ID와 정정 후 유효 수량만 조회한다. */
    interface QuantitySample {
        Long getItemId();
        BigDecimal getQuantity();
    }

    /**
     * 동일 점포·품목·업무의 최근 유효 수량을 품목별 최대 10건 조회한다.
     *
     * 취소된 원본은 순위를 매기기 전에 제외하고,
     * 정정은 원본 수량에 증감량을 합산하여 하나의 표본으로 처리한다.
     * 판매 차감량은 절댓값으로 변환하여 양수로 비교한다.
     *
     * 여러 품목의 최근 유효 이력을 한 번에 조회하면서 품목별로 최대 10건씩 선별한다.
     * 이를 위해 표준 JPQL로 표현하기 어려운 ROW_NUMBER() OVER (PARTITION BY ...)를
     * Native SQL로 작성한다.
     *
     * @param storeId 대상 점포 ID
     * @param itemIds 비교할 품목 ID 목록
     * @param movementType 원본 변동 유형(RECEIPT 또는 SALE)
     * @return 품목별 최근 유효 수량 표본
     */
    @Query(value = """
            WITH ranked AS (
                SELECT b.item_id,
                       m.id AS movement_id,
                       m.quantity_delta,
                       ROW_NUMBER() OVER (
                           PARTITION BY b.item_id
                           ORDER BY COALESCE(r.received_at, m.occurred_at) DESC,
                                    COALESCE(r.id, m.id) DESC
                       ) AS row_num
                FROM stock_movement m
                JOIN stock_balance b ON b.id = m.stock_balance_id
                LEFT JOIN stock_receipt_line l ON l.id = m.receipt_line_id
                LEFT JOIN stock_receipt r ON r.id = l.stock_receipt_id
                WHERE b.store_id = :storeId
                  AND b.item_id IN (:itemIds)
                  AND m.movement_type = :movementType
                  AND NOT EXISTS (
                      SELECT 1
                      FROM stock_movement cancellation
                      WHERE cancellation.revises_movement_id = m.id
                        AND cancellation.movement_type = 'CANCELLATION'
                  )
            )
            SELECT original.item_id AS itemId,
                   ABS(
                       CAST(original.quantity_delta AS DECIMAL(38, 0))
                       + COALESCE(SUM(correction.quantity_delta), 0)
                   ) AS quantity
            FROM ranked original
            LEFT JOIN stock_movement correction
              ON correction.revises_movement_id = original.movement_id
             AND correction.movement_type = 'CORRECTION'
            WHERE original.row_num <= 10
            GROUP BY original.item_id,
                     original.movement_id,
                     original.quantity_delta
            """, nativeQuery = true)
    List<QuantitySample> findRecentQuantitySamples(
            @Param("storeId") long storeId,
            @Param("itemIds") List<Long> itemIds,
            @Param("movementType") String movementType);


    /** 회전율 계산에 필요한 값만 읽어 원본 참조에 대한 추가 조회를 막는다. */
    interface TurnoverMovement {
        LocalDate getBusinessDate();
        Long getQuantityDelta();
        MovementType getMovementType();
        MovementType getOriginalType();
    }

    /** 소급 입력의 기록 순서와 무관하게 시작일 이전 증감 전체로 기초 재고를 구한다. */
    @Query("""
        SELECT COALESCE(SUM(CAST(m.quantityDelta AS BigDecimal)), 0)
        FROM StockMovement m
        WHERE m.stockBalance.id = :balanceId AND m.balanceVersion <= :version
          AND m.businessDate < :fromDate
        """)
    BigDecimal sumTurnoverOpeningQuantity(long balanceId, long version, LocalDate fromDate);

    /** 기간 내 증감만 현재고 스냅샷 버전까지 읽어 기초 재고와 중복 합산하지 않는다. */
    @Query("""
        SELECT m.businessDate AS businessDate, m.quantityDelta AS quantityDelta, m.movementType AS movementType,
               original.movementType AS originalType
        FROM StockMovement m LEFT JOIN m.revisesMovement original
        WHERE m.stockBalance.id = :balanceId AND m.balanceVersion <= :version
          AND m.businessDate >= :fromDate AND m.businessDate <= :toDate
        ORDER BY m.businessDate, m.balanceVersion
        """)
    List<TurnoverMovement> findTurnoverMovements(long balanceId, long version, LocalDate fromDate, LocalDate toDate);

    /** Entity를 로딩하지 않는 월·품목별 판매 집계 결과다. */
    interface MonthlySales {
        Integer getSalesYear();
        Integer getSalesMonth();
        Long getItemId();
        String getItemName();
        com.stockflow.stockflow.inventory.enums.InventoryUnit getUnit();
        Long getQuantity();
        Long getRevenue();
    }

    /** 원본 판매와 그 원본을 참조하는 조정만 처리 업무 월에 합산한다. */
    @Query("""
        SELECT year(m.businessDate) AS salesYear, month(m.businessDate) AS salesMonth,
               b.item.id AS itemId, b.item.name AS itemName, b.item.baseUnit AS unit,
               SUM(-m.quantityDelta) AS quantity, SUM(COALESCE(m.salesAmountDelta, 0)) AS revenue
        FROM StockMovement m JOIN m.stockBalance b LEFT JOIN m.revisesMovement original
        WHERE b.store.id = :storeId AND m.businessDate >= :fromDate AND m.businessDate < :untilDate
          AND (m.movementType = com.stockflow.stockflow.inventory.enums.MovementType.SALE
               OR (m.movementType IN (com.stockflow.stockflow.inventory.enums.MovementType.CORRECTION,
                                     com.stockflow.stockflow.inventory.enums.MovementType.CANCELLATION)
                   AND original.movementType = com.stockflow.stockflow.inventory.enums.MovementType.SALE))
        GROUP BY year(m.businessDate), month(m.businessDate), b.item.id, b.item.name, b.item.baseUnit
        ORDER BY year(m.businessDate), month(m.businessDate), b.item.id
        """)
    List<MonthlySales> aggregateMonthlySales(long storeId, LocalDate fromDate, LocalDate untilDate);

    /** 초기 재고와 단위 변경을 검사할 때 가장 최근에 기록된 변동을 확인한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<StockMovement> findFirstByStockBalance_IdOrderByBalanceVersionDesc(long balanceId);

    /** 조회를 시작할 때 읽은 현재고 버전까지만 버전 오름차순으로 반환한다. */
    List<StockMovement> findByStockBalance_IdAndBalanceVersionGreaterThanAndBalanceVersionLessThanEqualOrderByBalanceVersionAsc(
            long balanceId, long afterVersion, long currentVersion);


    /** 같은 현재고에 속하는 기존 입고·판매 변동을 정정·취소의 원본으로 조회한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<StockMovement> findByIdAndStockBalance_IdAndMovementTypeIn(
            long movementId, long balanceId, List<MovementType> types);

    /** 같은 원본에 이미 취소 변동이 기록됐는지 최신 상태로 확인한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<StockMovement> findFirstByRevisesMovement_IdAndMovementType(
            long originalId, MovementType type);

    /** 원본 판매를 점포, 한국 업무일, 품목으로 필터링해 조회한다. */
    @EntityGraph(attributePaths = "stockBalance")
    @Query("""
            select m from StockMovement m
            where m.stockBalance.store.id = :storeId
              and m.movementType = :type
              and (:fromDate is null or m.businessDate >= :fromDate)
              and (:toDate is null or m.businessDate <= :toDate)
              and (:itemId is null or m.stockBalance.item.id = :itemId)
            order by m.occurredAt desc, m.id desc
            """)
    Page<StockMovement> findSales(@Param("storeId") long storeId,
                                  @Param("type") MovementType type,
                                  @Param("fromDate") LocalDate fromDate,
                                  @Param("toDate") LocalDate toDate,
                                  @Param("itemId") Long itemId,
                                  Pageable pageable);

    /** 요청한 점포에 속하는 원본 판매 한 건을 찾는다. */
    Optional<StockMovement> findByIdAndStockBalance_Store_IdAndMovementType(
            long id, long storeId, MovementType type);

    /** 선택된 원본 판매들의 정정·취소 변동을 재고 반영 순서대로 읽는다. */
    List<StockMovement> findByRevisesMovement_IdInAndMovementTypeInOrderByBalanceVersionAsc(
            List<Long> originalIds, List<MovementType> types);

    /**
     * 선택한 입고 상세를 최초 입고 변동에 연결한다.
     *
     * @param lineId 원본 입고 상세 ID
     * @param type 조회할 원본 변동 유형
     * @return 조건에 맞는 원본 변동 또는 빈 결과
     */
    Optional<StockMovement> findByReceiptLine_IdAndMovementType(
            long lineId, MovementType type);

    /**
     * 품목과 현재고 잠금을 획득한 뒤 원본에 연결된 조정 이력을 최신 상태로 읽는다.
     *
     * 정정의 증감량은 이 결과를 원본에 적용한 직전 유효값을 기준으로 계산한다.
     *
     * @param originalId 조정 대상 원본 변동 ID
     * @param types 조회할 정정·취소 변동 유형
     * @return 재고 버전 오름차순으로 조회한 조정 이력
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<StockMovement> findLockedByRevisesMovement_IdAndMovementTypeInOrderByBalanceVersionAsc(
            long originalId, List<MovementType> types);

    /** 하루의 최종 유효 소비량을 기준 단위로 반환한다. */
    interface DailyConsumption {
        LocalDate getBusinessDate();
        BigDecimal getQuantity();
    }

    /** 원본 소모일에 정정을 합산하고, 취소된 기록은 표본에서 제외한다. */
    @Query("""
        SELECT COALESCE(original.businessDate, m.businessDate) AS businessDate,
               -SUM(CAST(m.quantityDelta AS BigDecimal)) AS quantity
        FROM StockMovement m LEFT JOIN m.revisesMovement original
        WHERE m.stockBalance.id = :balanceId AND m.balanceVersion <= :version
          AND (m.movementType = :consumptionType
               OR (m.movementType = com.stockflow.stockflow.inventory.enums.MovementType.CORRECTION
                   AND original.movementType = :consumptionType))
          AND COALESCE(original.businessDate, m.businessDate) >= :from
          AND COALESCE(original.businessDate, m.businessDate) < :until
          AND NOT EXISTS (
              SELECT cancellation.id FROM StockMovement cancellation
              WHERE cancellation.revisesMovement.id = COALESCE(original.id, m.id)
                AND cancellation.stockBalance.id = :balanceId
                AND cancellation.balanceVersion <= :version
                AND cancellation.movementType = com.stockflow.stockflow.inventory.enums.MovementType.CANCELLATION
          )
        GROUP BY COALESCE(original.businessDate, m.businessDate)
        """)
    List<DailyConsumption> findRecommendationConsumption(
            long balanceId, long version, MovementType consumptionType, LocalDate from, LocalDate until);

}
