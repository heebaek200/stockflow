package com.stockflow.stockflow.recommendation.repository;

import com.stockflow.stockflow.recommendation.entity.RecommendationSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 추천 스냅샷 저장 및 AI 설명 갱신을 담당한다. */
public interface RecommendationSnapshotRepository
        extends JpaRepository<RecommendationSnapshot, Long> {

    /**
     * 인증된 점주가 소유한 점포의 추천 스냅샷에 AI 설명만 저장한다.
     *
     * 점주·점포·품목·스냅샷 식별자를 함께 검사하여
     * 다른 테넌트의 추천 결과가 변경되는 것을 방지한다.
     *
     * 이미 저장된 설명은 덮어쓰지 않으며
     * 기존 추천 수량과 계산 근거 및 경고는 변경하지 않는다.
     *
     * @return 설명 저장에 성공하면 1, 대상이 없거나 이미 저장됐다면 0
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE RecommendationSnapshot snapshot
            SET snapshot.aiExplanation = :explanation
            WHERE snapshot.id = :snapshotId
              AND snapshot.aiExplanation IS NULL
              AND snapshot.item.id IN (
                  SELECT item.id
                  FROM Item item
                  WHERE item.id = :itemId
                    AND item.store.id = :storeId
                    AND item.store.owner.id = :ownerId
              )
            """)
    int saveAiExplanation(
            @Param("snapshotId") long snapshotId,
            @Param("itemId") long itemId,
            @Param("storeId") long storeId,
            @Param("ownerId") long ownerId,
            @Param("explanation") String explanation);
}
