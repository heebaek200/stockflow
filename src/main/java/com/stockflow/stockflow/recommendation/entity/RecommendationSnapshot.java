package com.stockflow.stockflow.recommendation.entity;

import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.recommendation.enums.RecommendationSource;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import tools.jackson.databind.JsonNode;

/** 추천 이력 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "recommendation_snapshot")
public class RecommendationSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false)
    private Item item;

    @Column(name = "calculated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime calculatedAt;

    @Column(name = "expected_receipt_on", nullable = false)
    private LocalDate expectedReceiptOn;

    @Column(name = "target_month", nullable = false)
    private LocalDate targetMonth;

    @Column(name = "recommended_quantity", nullable = false)
    private Long recommendedQuantity;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "source_type", nullable = false, length = 32)
    private RecommendationSource sourceType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "calculation_input", nullable = false)
    private JsonNode calculationInput;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "result_details", nullable = false)
    private JsonNode resultDetails;

    @Column(name = "ai_explanation", columnDefinition = "TEXT")
    private String aiExplanation;

    /** 산정 당시의 입력과 결과를 저장할 추천 스냅샷을 만든다. */
    public static RecommendationSnapshot record(
            Item item, LocalDateTime calculatedAtUtc, LocalDate expectedReceiptOn,
            LocalDate targetMonthStart, long recommendedQuantity, RecommendationSource sourceType,
            JsonNode calculationInput, JsonNode resultDetails) {
        RecommendationSnapshot snapshot = new RecommendationSnapshot();
        snapshot.item = item;
        snapshot.calculatedAt = calculatedAtUtc;
        snapshot.expectedReceiptOn = expectedReceiptOn;
        snapshot.targetMonth = targetMonthStart;
        snapshot.recommendedQuantity = recommendedQuantity;
        snapshot.sourceType = sourceType;
        snapshot.calculationInput = calculationInput;
        snapshot.resultDetails = resultDetails;
        return snapshot;
    }
}
