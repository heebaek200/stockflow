package com.stockflow.stockflow.board.repository;

import com.stockflow.stockflow.board.entity.OwnerPostComment;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/** 부모 글에 속한 미삭제 댓글만 조회하고 글 삭제 시 함께 숨긴다. */
public interface OwnerPostCommentRepository extends JpaRepository<OwnerPostComment, Long> {
    Optional<OwnerPostComment> findByIdAndPost_IdAndDeletedAtIsNull(long id, long postId);
    long countByPost_IdAndDeletedAtIsNull(long postId);
    @Query(value = """
        SELECT c.* FROM owner_post_comment c WHERE c.owner_post_id = :postId AND c.deleted_at IS NULL
        ORDER BY c.created_at ASC, c.id ASC LIMIT :size OFFSET :offset
        """, nativeQuery = true)
    List<OwnerPostComment> findPage(@Param("postId") long postId, @Param("size") long size, @Param("offset") long offset);
    @Modifying
    @Query("update OwnerPostComment c set c.deletedAt = :now where c.post.id = :postId and c.deletedAt is null")
    void deleteChildren(@Param("postId") long postId, @Param("now") LocalDateTime now);
}

