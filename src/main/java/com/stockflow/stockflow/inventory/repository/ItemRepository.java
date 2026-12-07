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
     * 현재 점포의 활성 품목을 ID 내림차순으로 한 페이지 조회한다.
     *
     * REST API의 페이지 번호는 64비트 정수다. JPA 표준 페이징의
     * {@code setFirstResult(int)}는 32비트 오프셋을 받으므로,
     * 계산한 오프셋을 {@code long}으로 유지해 MySQL {@code LIMIT/OFFSET}에 바인딩한다.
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
