package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.StockBalance;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 품목별 현재고를 조회하고 재고 변경을 직렬화한다. */
public interface StockBalanceRepository extends JpaRepository<StockBalance, Long> {

    Optional<StockBalance> findByStore_IdAndItem_Id(long storeId, long itemId);

    /** 같은 품목의 다음 변경이 현재 트랜잭션의 완료를 기다리도록 현재고 행을 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<StockBalance> findLockedByStore_IdAndItem_Id(long storeId, long itemId);

    /** 수량 증감이 0인 변동에도 현재고 버전을 한 번 올린다. */
    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE StockBalance b
               SET b.quantity = :quantity,
                   b.version = b.version + 1,
                   b.updatedAt = :updatedAt
             WHERE b.id = :id AND b.version = :expectedVersion
            """)
    int advanceVersion(@Param("id") long id,
                       @Param("expectedVersion") long expectedVersion,
                       @Param("quantity") long quantity,
                       @Param("updatedAt") LocalDateTime updatedAt);
}