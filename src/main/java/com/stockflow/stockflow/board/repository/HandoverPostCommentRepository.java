package com.stockflow.stockflow.board.repository;

import com.stockflow.stockflow.board.entity.HandoverPostComment;

import java.time.LocalDateTime;
import java.util.*;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/**
 * 댓글은 점포를 확인한 부모 글 안에서만 조회·변경한다.
 */
public interface HandoverPostCommentRepository extends JpaRepository<HandoverPostComment, Long> {
    Optional<HandoverPostComment> findByIdAndPost_IdAndDeletedAtIsNull(long id, long postId);

    long countByPost_IdAndDeletedAtIsNull(long postId);

    @Query(value = """
            SELECT * FROM handover_post_comment WHERE handover_post_id = :postId AND deleted_at IS NULL
            ORDER BY created_at, id LIMIT :size OFFSET :offset
            """, nativeQuery = true)
    List<HandoverPostComment> findPage(@Param("postId") long postId, @Param("size") long size, @Param("offset") long offset);

    @Modifying
    @Query("update HandoverPostComment c set c.deletedAt = :now where c.post.id = :postId and c.deletedAt is null")
    void deleteChildren(@Param("postId") long postId, @Param("now") LocalDateTime now);
}
