package com.stockflow.stockflow.board.repository;

import com.stockflow.stockflow.board.entity.HandoverPostComment;

import java.time.LocalDateTime;
import java.util.*;
import org.springframework.data.domain.Pageable;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

/**
 * 댓글은 점포를 확인한 부모 글 안에서만 조회·변경한다.
 */
public interface HandoverPostCommentRepository extends JpaRepository<HandoverPostComment, Long> {
    Optional<HandoverPostComment> findByIdAndPost_IdAndDeletedAtIsNull(long id, long postId);

    long countByPost_IdAndDeletedAtIsNull(long postId);

    /** 단일값 작성자 연관관계만 함께 읽어 페이징을 유지하며 추가 조회를 막는다. */
    @Query("""
            select c from HandoverPostComment c
            left join fetch c.authorOwner
            left join fetch c.authorStaff
            where c.post.id = :postId and c.deletedAt is null
            order by c.createdAt, c.id
            """)
    List<HandoverPostComment> findPage(@Param("postId") long postId, Pageable pageable);

    @Modifying
    @Query("update HandoverPostComment c set c.deletedAt = :now where c.post.id = :postId and c.deletedAt is null")
    void deleteChildren(@Param("postId") long postId, @Param("now") LocalDateTime now);
}
