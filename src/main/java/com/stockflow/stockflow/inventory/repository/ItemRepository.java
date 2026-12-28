package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.Item;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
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

    /** 수량 비교 대상 중 해당 점포에 소속된 활성 품목 ID만 일괄 조회한다. */
    @Query("""
        SELECT i.id
        FROM Item i
        WHERE i.store.id = :storeId
          AND i.id IN :itemIds
          AND i.deletedAt IS NULL
        """)
    List<Long> findActiveItemIds(
            @Param("storeId") long storeId,
            @Param("itemIds") List<Long> itemIds);

    /** 과거 이력 조회를 위해 논리 삭제된 품목도 포함하여 조회한다. */
    Optional<Item> findByStore_IdAndId(long storeId, long itemId);

    long countByStore_IdAndDeletedAtIsNull(long storeId);

    /** 현재 점포의 활성 품목을 ID 내림차순으로 한 페이지 조회한다. */
    List<Item> findByStore_IdAndDeletedAtIsNullOrderByIdDesc(long storeId, Pageable pageable);

    /** 품목 행을 잠그고 DB의 현재 삭제 상태만 읽는다. 0은 활성, 1은 삭제 상태다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT CASE WHEN i.deletedAt IS NULL THEN 0 ELSE 1 END
        FROM Item i
        WHERE i.store.id = :storeId AND i.id = :itemId
        """)
    Optional<Integer> findLockedDeletionFlag(@Param("storeId") long storeId,
                                             @Param("itemId") long itemId);

}
