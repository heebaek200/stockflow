package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse.Calculation;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse.DayTypeDemand;
import com.stockflow.stockflow.recommendation.entity.RecommendationSnapshot;
import com.stockflow.stockflow.recommendation.enums.RecommendationDataSource;
import com.stockflow.stockflow.recommendation.enums.RecommendationSource;
import com.stockflow.stockflow.recommendation.enums.RecommendationWarning;
import com.stockflow.stockflow.recommendation.repository.RecommendationSnapshotRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/** 계산에 성공한 추천만 스냅샷으로 저장하고 공개 응답을 만든다. */
@Component
@RequiredArgsConstructor
class RecommendationSnapshotWriter {

    private final RecommendationSnapshotRepository snapshots;
    private final ObjectMapper json;

    /** 추천 서비스의 트랜잭션에서 당시 설정과 결과를 저장한다. */
    RecommendationResponse save(Item item, OffsetDateTime calculatedAt, LocalDate expectedReceiptOn,
                                YearMonth targetMonth, Result result) {
        // DB의 마이크로초 정밀도에 맞춰 저장 시각과 응답 시각을 일치시킨다.
        OffsetDateTime utcAt = calculatedAt.withOffsetSameInstant(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);

        ObjectNode calculationInput = json.valueToTree(result.calculation());
        calculationInput.put("unit", item.getBaseUnit().name());

        ObjectNode resultDetails = json.createObjectNode();
        resultDetails.set("dayTypeDemands", json.valueToTree(result.dayTypeDemands()));
        resultDetails.set("warnings", json.valueToTree(result.warnings()));
        resultDetails.put("explanation", result.explanation());
        var parts=RecommendationExplanationTemplates.basic(result.recommendedQuantity());
        resultDetails.set("explanationParts",json.valueToTree(parts));
        resultDetails.put("explanationTemplateVersion",RecommendationExplanationTemplates.VERSION);

        RecommendationSnapshot snapshot = snapshots.save(RecommendationSnapshot.record(
                item, utcAt.toLocalDateTime(), expectedReceiptOn, targetMonth.atDay(1),
                result.recommendedQuantity(), result.sourceType(), calculationInput, resultDetails));

        return new RecommendationResponse(
                snapshot.getId(), item.getId(), utcAt, expectedReceiptOn, targetMonth.toString(),
                result.recommendedQuantity(), item.getBaseUnit(), RecommendationDataSource.valueOf(result.sourceType().name()),
                result.dayTypeDemands(), result.warnings(), result.explanation(), null, result.calculation())
                .withComposition(parts,RecommendationExplanationTemplates.VERSION);
    }

    /** 출처와 수량이 확정돼 저장할 수 있는 결과다. */
    record Result(long recommendedQuantity, RecommendationSource sourceType, Calculation calculation,
                  List<DayTypeDemand> dayTypeDemands, List<RecommendationWarning> warnings, String explanation) {}
}
