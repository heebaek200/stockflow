package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.notification.dto.StockAlertCandidate;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 품목별 현재고를 조회하고 재고 변경을 직렬화한다. */
public interface StockBalanceRepository extends JpaRepository<StockBalance, Long> {

    /** 예약 시각이 지난 현재 부족·과잉 상태의 활성 품목을 조회한다. 채널은 처리 시 최신 값으로 확인한다. */
    @Query("""
            SELECT new com.stockflow.stockflow.notification.dto.StockAlertCandidate(
                s.owner.id, s.id, i.id,
                CASE
                    WHEN i.shortageThreshold IS NOT NULL AND b.quantity < i.shortageThreshold
                        THEN com.stockflow.stockflow.notification.enums.NotificationType.STOCK_SHORTAGE
                    ELSE com.stockflow.stockflow.notification.enums.NotificationType.STOCK_EXCESS
                END,
                s.stockHeaderEnabled, s.stockEmailEnabled)
            FROM StockBalance b
            JOIN b.item i
            JOIN b.store s
            WHERE i.deletedAt IS NULL
              AND (HOUR(s.stockAlertTime) * 60 + MINUTE(s.stockAlertTime)) <= :currentMinute
              AND (s.stockHeaderEnabled = true OR s.stockEmailEnabled = true)
              AND ((i.shortageThreshold IS NOT NULL AND b.quantity < i.shortageThreshold)
                OR (i.overstockThreshold IS NOT NULL AND b.quantity > i.overstockThreshold))
            """)
    List<StockAlertCandidate> findStockAlertsDueBefore(@Param("currentMinute") int currentMinute);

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
