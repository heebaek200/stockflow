package com.stockflow.stockflow.recommendation.repository;

import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.recommendation.entity.RecommendationSnapshot;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 추천 스냅샷 저장, 이력 조회 및 AI 설명 갱신을 담당한다. */
public interface RecommendationSnapshotRepository
        extends JpaRepository<RecommendationSnapshot, Long> {

    /** 당시 계산 JSON은 그대로 두고 검증된 설명과 구성만 원자적으로 추가한다. 레거시는 소급 보완하지 않는다. */
    @Modifying(flushAutomatically=true,clearAutomatically=true)
    @Query(value="""
            UPDATE recommendation_snapshot s JOIN item i ON i.id=s.item_id JOIN store st ON st.id=i.store_id
            SET s.ai_explanation=:explanation,s.result_details=JSON_SET(s.result_details,
                '$.explanationParts',CAST(:parts AS JSON),'$.explanationTemplateVersion',:version)
            WHERE s.id=:snapshotId AND i.id=:itemId AND st.id=:storeId AND st.owner_id=:ownerId AND s.ai_explanation IS NULL
              AND JSON_UNQUOTE(JSON_EXTRACT(s.result_details,'$.explanationTemplateVersion'))=:version
            """,nativeQuery=true)
    int saveAiExplanationWithComposition(@Param("snapshotId") long snapshotId,@Param("itemId") long itemId,
            @Param("storeId") long storeId,@Param("ownerId") long ownerId,@Param("explanation") String explanation,
            @Param("parts") String parts,@Param("version") String version);

    /** 품목명을 부분 검색하고 해당 조회의 이력이 있는 삭제 품목을 한 번씩 포함한다. */
    @Query("""
            SELECT i
              FROM Item i
             WHERE i.store.id = :storeId
               AND i.store.owner.id = :ownerId
               AND LOCATE(:keyword, i.name) > 0
               AND (i.deletedAt IS NULL
                    OR (:trend = FALSE AND EXISTS (
                        SELECT s.id FROM RecommendationSnapshot s WHERE s.item = i
                    ))
                    OR (:trend = TRUE AND EXISTS (
                        SELECT line.id FROM PurchaseOrderLine line
                          JOIN line.purchaseOrder p
                         WHERE line.item = i AND p.store.id = :storeId AND p.deletedAt IS NULL
                    )))
             ORDER BY i.id DESC
            """)
    Page<Item> findHistoryItems(
            @Param("ownerId") long ownerId,
            @Param("storeId") long storeId,
            @Param("trend") boolean trend,
            @Param("keyword") String keyword,
            Pageable pageable);

    /**
     * 소유 점주의 점포별 추천 이력을 조회한다.
     * 기간과 품목 조건은 선택적으로 적용한다.
     * 논리 삭제된 품목도 과거 추천 이력에 포함한다.
     */
    @EntityGraph(attributePaths = "item")
    @Query("""
            SELECT snapshot
            FROM RecommendationSnapshot snapshot
            WHERE snapshot.item.store.owner.id = :ownerId
              AND snapshot.item.store.id = :storeId
              AND (:itemId IS NULL OR snapshot.item.id = :itemId)
              AND (:fromAt IS NULL OR snapshot.calculatedAt >= :fromAt)
              AND (:toAt IS NULL OR snapshot.calculatedAt < :toAt)
            ORDER BY snapshot.calculatedAt DESC, snapshot.id DESC
            """)
    Page<RecommendationSnapshot> findHistory(
            @Param("ownerId") long ownerId,
            @Param("storeId") long storeId,
            @Param("itemId") Long itemId,
            @Param("fromAt") LocalDateTime fromAt,
            @Param("toAt") LocalDateTime toAt,
            Pageable pageable);

    /**
     * 소유 점주의 해당 점포에 저장된 추천 상세를 조회한다.
     * 추천 ID가 일치하더라도 다른 점포의 데이터는 반환하지 않는다.
     */
    @EntityGraph(attributePaths = "item")
    @Query("""
            SELECT snapshot
            FROM RecommendationSnapshot snapshot
            WHERE snapshot.id = :recommendationId
              AND snapshot.item.store.id = :storeId
              AND snapshot.item.store.owner.id = :ownerId
            """)
    Optional<RecommendationSnapshot> findHistoryDetail(
            @Param("ownerId") long ownerId,
            @Param("storeId") long storeId,
            @Param("recommendationId") long recommendationId);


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
