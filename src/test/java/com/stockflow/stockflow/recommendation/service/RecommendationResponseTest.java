package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 근거 부족이 권장량 0과 다른 응답임을 JSON 계약으로 검증한다. */
class RecommendationResponseTest {

    @Test
    void exposesUnavailableAsExplicitNullFieldsAndEmptyDemands() {
        OffsetDateTime calculatedAt = OffsetDateTime.parse("2026-12-14T05:00:00Z");
        RecommendationResponse response = RecommendationResponse.unavailable(
                42, calculatedAt, LocalDate.of(2027, 1, 5), YearMonth.of(2027, 1),
                InventoryUnit.G, "산정에 사용할 소비 근거가 부족합니다.");
        JsonMapper mapper = JsonMapper.builder().build();
        JsonNode json = mapper.readTree(mapper.writeValueAsString(response));

        assertThat(json.path("id").isNull()).isTrue();
        assertThat(json.path("recommendedQuantity").isNull()).isTrue();
        assertThat(json.path("calculation").isNull()).isTrue();
        assertThat(json.path("aiExplanation").isNull()).isTrue();
        assertThat(json.path("sourceType").asString()).isEqualTo("NONE");
        assertThat(json.path("dayTypeDemands").isArray()).isTrue();
        assertThat(json.path("dayTypeDemands").size()).isZero();
        assertThat(json.path("warnings").isArray()).isTrue();
        assertThat(json.path("warnings").size()).isZero();
        assertThat(json.path("explanation").asString()).isNotBlank();
        assertThat(json.path("itemId").asLong()).isEqualTo(42);
        assertThat(json.path("unit").asString()).isEqualTo("G");
        assertThat(json.path("targetMonth").asString()).isEqualTo("2027-01");
        assertThat(json.path("expectedReceiptOn").asString()).isEqualTo("2027-01-05");
        assertThat(OffsetDateTime.parse(json.path("calculatedAt").asString())).isEqualTo(calculatedAt);
    }
}
