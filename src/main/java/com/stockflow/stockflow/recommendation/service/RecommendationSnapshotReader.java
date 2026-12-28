package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse.Calculation;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse.DayTypeDemand;
import com.stockflow.stockflow.recommendation.entity.RecommendationSnapshot;
import com.stockflow.stockflow.recommendation.enums.RecommendationDataSource;
import com.stockflow.stockflow.recommendation.enums.RecommendationWarning;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 저장된 발주 추천 스냅샷을 API 응답으로 복원한다.
 * 현재 설정이나 재고를 사용하여 과거 추천을 다시 계산하지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class RecommendationSnapshotReader {

    private final ObjectMapper json;

    /**
     * 추천 당시의 계산 근거와 결과를 검증하고 복원한다.
     * 손상된 데이터는 임의로 보정하지 않고 내부 오류로 처리한다.
     */
    RecommendationResponse read(RecommendationSnapshot snapshot) {
        try {
            var result=restore(snapshot);
            // 구성 정보 손상은 계산 필드 복원 실패와 구분하여 원문 표시로 대체한다.
            try {
                var details=snapshot.getResultDetails();
                if(!details.path("explanationParts").isArray() || !details.path("explanationTemplateVersion").isString()) return result;
                var parts=new java.util.ArrayList<com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart>();
                for(var part:details.path("explanationParts")) {
                    if(!part.isString()) return result;
                    parts.add(com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart.valueOf(part.asText()));
                }
                return result.withComposition(parts,details.path("explanationTemplateVersion").asText());
            } catch(RuntimeException invalidComposition) { return result; }
        } catch (JacksonException | IllegalArgumentException
                 | IllegalStateException exception) {

            // JSON 원문과 예외 메시지에는 민감한 정보가 포함될 수 있다.
            // 장애 추적에 필요한 스냅샷 ID와 오류 유형만 기록한다.
            log.error("Recommendation snapshot restore failed snapshotId={} type={}",
                    snapshot.getId(),
                    exception.getClass().getSimpleName());

            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
    }

    /** 저장 당시의 JSON과 컬럼을 사용하여 추천 응답을 복원한다. */
    private RecommendationResponse restore(RecommendationSnapshot snapshot) {

        JsonNode input = snapshot.getCalculationInput();
        JsonNode details = snapshot.getResultDetails();

        // 역직렬화 전에 필수값 누락과 잘못된 JSON 구조를 검사한다.
        validateCalculation(input);
        validateResult(details);

        // 원본 영속 객체의 JSON이 변경되지 않도록 복사한다.
        ObjectNode fields = ((ObjectNode) input).deepCopy();

        // 추천 당시 저장된 기준 단위를 문자열 Enum으로 복원한다.
        InventoryUnit unit = InventoryUnit.valueOf(
                fields.remove("unit").stringValue());

        // 단위를 제외한 계산 근거와 저장 당시 설정을 복원한다.
        Calculation calculation = json.treeToValue(
                fields, Calculation.class);

        // 날짜 유형별 예상 수요와 경고, 기본 설명을 복원한다.
        StoredResult result = json.treeToValue(
                details, StoredResult.class);

        // 산정 당시 정보만 사용하여 기존 추천 응답 계약을 유지한다.
        return new RecommendationResponse(
                snapshot.getId(),
                snapshot.getItem().getId(),
                snapshot.getCalculatedAt().atOffset(ZoneOffset.UTC),
                snapshot.getExpectedReceiptOn(),
                YearMonth.from(snapshot.getTargetMonth()).toString(),
                snapshot.getRecommendedQuantity(),
                unit,
                RecommendationDataSource.valueOf(
                        snapshot.getSourceType().name()),
                result.dayTypeDemands(),
                result.warnings(),
                result.explanation(),
                snapshot.getAiExplanation(),
                calculation);
    }

    /** 추천 계산 근거와 품목별 설정의 필수값을 검사한다. */
    private static void validateCalculation(JsonNode input) {

        // 누락된 숫자가 기본값 0으로 복원되는 것을 방지한다.
        requireFields(input,
                "unit",
                "currentStock",
                "expectedCoverageConsumption",
                "expectedAvailableStock",
                "safetyStock",
                "observedDays",
                "receiptCount",
                "settings");

        // 숫자 형식의 Enum이 선언 순서로 변환되지 않도록 검사한다.
        if (!input.get("unit").isString()) {
            throw new IllegalStateException("Invalid snapshot unit");
        }

        JsonNode settings = input.get("settings");

        // 추천 실행 당시 적용한 필수 설정을 검사한다.
        requireFields(settings,
                "lookbackDays",
                "coverageDays",
                "forecastBasis",
                "safetyStockBasis",
                "safetyStockRate",
                "minimumOrderQuantity",
                "orderMultiple");

        // 산정 기준과 안전재고 기준은 문자열 Enum만 허용한다.
        if (!settings.get("forecastBasis").isString()
                || !settings.get("safetyStockBasis").isString()) {
            throw new IllegalStateException("Invalid snapshot settings");
        }

        // 납품 소요량 기준을 사용한 경우 납품 소요 일수가 필요하다.
        if ("LEAD_TIME_CONSUMPTION_PERCENT".equals(
                settings.get("safetyStockBasis").stringValue())) {
            requireFields(settings, "leadTimeDays");
        }
    }

    /** 추천 결과의 예상 수요, 경고 목록과 기본 설명을 검사한다. */
    private static void validateResult(JsonNode details) {

        requireFields(details,
                "dayTypeDemands",
                "warnings",
                "explanation");

        JsonNode demands = details.get("dayTypeDemands");
        JsonNode warnings = details.get("warnings");
        JsonNode explanation = details.get("explanation");

        // 예상 수요와 경고는 배열 구조로 저장돼 있어야 한다.
        if (!demands.isArray() || !warnings.isArray()) {
            throw new IllegalStateException("Invalid snapshot arrays");
        }

        // 날짜 유형별 예상 소모량의 필수값을 검사한다.
        for (JsonNode demand : demands) {
            requireFields(demand, "dayType", "estimatedQuantity");

            if (!demand.get("dayType").isString()
                    || !demand.get("estimatedQuantity").isNumber()) {
                throw new IllegalStateException("Invalid snapshot demand");
            }
        }

        // 경고가 없는 빈 배열은 정상이며 각 경고는 문자열이어야 한다.
        for (JsonNode warning : warnings) {
            if (!warning.isString()) {
                throw new IllegalStateException("Invalid snapshot warning");
            }
        }

        // 기본 설명은 AI 설명 생성 여부와 관계없이 반드시 존재해야 한다.
        if (!explanation.isString()
                || explanation.stringValue().isBlank()) {
            throw new IllegalStateException("Invalid snapshot explanation");
        }
    }

    /** JSON 객체와 지정한 필드의 존재 여부 및 null 여부를 검사한다. */
    private static void requireFields(JsonNode node, String... fields) {

        if (node == null || !node.isObject()) {
            throw new IllegalStateException("Invalid snapshot object");
        }

        // 저장 데이터의 필수 필드가 하나라도 누락되면 복원을 중단한다.
        for (String field : fields) {
            if (!node.hasNonNull(field)) {
                throw new IllegalStateException("Missing snapshot field");
            }
        }
    }

    /** 스냅샷의 result_details JSON에 저장된 추천 결과 구조다. */
    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown=true)
    private record StoredResult(
            List<DayTypeDemand> dayTypeDemands,
            List<RecommendationWarning> warnings,
            String explanation) {
    }
}
