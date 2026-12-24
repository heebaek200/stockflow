package com.stockflow.stockflow.board.repository;

import com.stockflow.stockflow.board.entity.OwnerPost;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/** 부모 글 잠금과 검색·건수에 동일한 조건을 적용한다. */
public interface OwnerPostRepository extends JpaRepository<OwnerPost, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from OwnerPost p where p.id = :id")
    Optional<OwnerPost> lockById(@Param("id") long id);

    interface PostRow {
        long getId();
        long getOwnerId();
        String getCreatedAtText();

        // UTC DATETIME의 날짜와 시각을 JVM 기본 시간대 변환 없이 그대로 읽는다.
        default LocalDateTime getCreatedAt() {
            return LocalDateTime.parse(getCreatedAtText().replace(' ', 'T'));
        }
        String getCategory();
        String getTitle();
    }

    interface AuthorRow {
        long getId();
        String getDisplayName();
    }

    @Query(value = """
            SELECT id FROM owner WHERE display_name COLLATE utf8mb4_0900_bin = :name
            UNION ALL
            SELECT owner_id FROM owner_withdrawal WHERE :name COLLATE utf8mb4_0900_bin = '탈퇴한 점주'
            """, nativeQuery = true)
    List<Long> findAuthorIds(@Param("name") String name);

    @Query(value = """
            SELECT i.id, COALESCE(o.display_name, '탈퇴한 점주') AS displayName
            FROM owner_identity i LEFT JOIN owner o ON o.id = i.id WHERE i.id IN (:ids)
            """, nativeQuery = true)
    List<AuthorRow> findAuthors(@Param("ids") List<Long> ids);

    String COLUMNS = "SELECT id, owner_id AS ownerId, CAST(created_at AS CHAR) AS createdAtText, category, title";
    String ACTIVE = " FROM owner_post WHERE deleted_at IS NULL";
    String BY_TITLE = ACTIVE + " AND title LIKE :title ESCAPE '!'";
    String BY_AUTHOR = ACTIVE + " AND owner_id IN (:ids)";
    String PAGE = " ORDER BY created_at DESC, id DESC LIMIT :size OFFSET :offset";

    @Query(value = "SELECT COUNT(*)" + ACTIVE, nativeQuery = true)
    long countActive();

    @Query(value = COLUMNS + ACTIVE + PAGE, nativeQuery = true)
    List<PostRow> findActivePage(@Param("size") long size, @Param("offset") long offset);

    @Query(value = "SELECT COUNT(*)" + BY_TITLE, nativeQuery = true)
    long countByTitle(@Param("title") String title);

    @Query(value = COLUMNS + BY_TITLE + PAGE, nativeQuery = true)
    List<PostRow> findTitlePage(@Param("title") String title, @Param("size") long size, @Param("offset") long offset);

    @Query(value = "SELECT COUNT(*)" + BY_AUTHOR, nativeQuery = true)
    long countByAuthors(@Param("ids") List<Long> ids);

    @Query(value = COLUMNS + BY_AUTHOR + PAGE, nativeQuery = true)
    List<PostRow> findAuthorPage(@Param("ids") List<Long> ids, @Param("size") long size, @Param("offset") long offset);
}
