package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.Item;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** 품목의 기본 저장 및 조회를 제공한다. */
public interface ItemRepository extends JpaRepository<Item, Long> {

    /** 신규 재고 변경과 품목 단위 변경·삭제가 같은 품목 행을 먼저 잠그도록 한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Item> findLockedByStore_IdAndId(long storeId, long itemId);

    Optional<Item> findByStore_IdAndIdAndDeletedAtIsNull(long storeId, long itemId);

    long countByStore_IdAndDeletedAtIsNull(long storeId);

    /**
     * 활성 품목을 ID 내림차순으로 조회한다.
     * 64비트 페이지 계약을 유지하기 위해 MySQL OFFSET에 long 값을 바인딩한다.
     */
    @Query(value = """
        SELECT i.*
        FROM item i
        WHERE i.store_id = :storeId AND i.deleted_at IS NULL
        ORDER BY i.id DESC
        LIMIT :size OFFSET :offset
        """, nativeQuery = true)
    List<Item> findActivePage(@Param("storeId") long storeId,
                              @Param("size") long size, @Param("offset") long offset);

}
