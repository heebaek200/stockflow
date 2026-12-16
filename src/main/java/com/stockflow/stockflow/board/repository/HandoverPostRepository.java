package com.stockflow.stockflow.board.repository;

import com.stockflow.stockflow.board.entity.HandoverPost;
import jakarta.persistence.LockModeType;

import java.util.*;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/**
 * 점포 범위와 공개 이름 검색 조건을 건수·목록에 동일하게 적용한다.
 */
public interface HandoverPostRepository extends JpaRepository<HandoverPost, Long> {
    Optional<HandoverPost> findByIdAndStore_Id(long id, long storeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from HandoverPost p where p.id = :id and p.store.id = :storeId")
    Optional<HandoverPost> lockInStore(@Param("id") long id, @Param("storeId") long storeId);

    // 공개 이름의 대소문자·악센트 일치는 MySQL 이진 콜레이션으로 보장한다.
    String FILTER = """
            FROM handover_post p
            LEFT JOIN owner o ON o.id = p.author_owner_id
            LEFT JOIN staff s ON s.id = p.author_staff_id
            WHERE p.store_id = :storeId AND p.deleted_at IS NULL
            AND (:title IS NULL OR p.title LIKE :title ESCAPE '!')
            AND (:name IS NULL OR
                 (CASE WHEN p.author_owner_id IS NOT NULL THEN o.display_name
                       WHEN s.deleted_at IS NOT NULL THEN '삭제된 점원' ELSE s.display_name END)
                 COLLATE utf8mb4_0900_bin = :name)
            """;

    @Query(value = "SELECT COUNT(*) " + FILTER, nativeQuery = true)
    long countSearch(@Param("storeId") long storeId, @Param("title") String title, @Param("name") String name);

    @Query(value = "SELECT p.* " + FILTER + " ORDER BY p.created_at DESC, p.id DESC LIMIT :size OFFSET :offset", nativeQuery = true)
    List<HandoverPost> findPage(@Param("storeId") long storeId, @Param("title") String title,
                                @Param("name") String name, @Param("size") long size, @Param("offset") long offset);
}
