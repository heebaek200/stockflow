package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.Stocktake;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;

/** 실사의 기본 저장 및 조회를 제공한다. */
public interface StocktakeRepository extends JpaRepository<Stocktake, Long> {

    /** 점포·기간·품목에 맞는 실사를 기록 시각과 ID 내림차순으로 조회한다. */
    @EntityGraph(attributePaths = "stockBalance")
    @Query("""
            select t from Stocktake t
            where t.stockBalance.store.id = :storeId
              and (:fromUtc is null or t.countedAt >= :fromUtc)
              and (:toUtc is null or t.countedAt < :toUtc)
              and (:itemId is null or t.stockBalance.item.id = :itemId)
            order by t.countedAt desc, t.id desc
            """)
    Page<Stocktake> findHistory(@Param("storeId") long storeId,
                                @Param("fromUtc") LocalDateTime fromUtc,
                                @Param("toUtc") LocalDateTime toUtc,
                                @Param("itemId") Long itemId,
                                Pageable pageable);
}
