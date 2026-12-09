package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.StockReceipt;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

/** 실입고의 기본 저장 및 조회를 제공한다. */
public interface StockReceiptRepository extends JpaRepository<StockReceipt, Long> {

    /** 점포 범위의 입고 헤더를 기간과 품목 조건으로 조회한다. */
    @Query("""
        select r from StockReceipt r
        where r.store.id = :storeId
          and (:fromUtc is null or r.receivedAt >= :fromUtc)
          and (:toUtc is null or r.receivedAt < :toUtc)
          and (:itemId is null or exists (
              select l.id from StockReceiptLine l
              where l.stockReceipt = r and l.item.id = :itemId
          ))
        order by r.receivedAt desc, r.id desc
        """)
    Page<StockReceipt> findHistory(@Param("storeId") long storeId,
                                   @Param("fromUtc") LocalDateTime fromUtc,
                                   @Param("toUtc") LocalDateTime toUtc,
                                   @Param("itemId") Long itemId, Pageable pageable);

    /** 다른 점포의 입고 ID가 상세 조회에 사용되지 않도록 점포 ID도 함께 검사한다. */
    Optional<StockReceipt> findByStore_IdAndId(long storeId, long receiptId);

}
