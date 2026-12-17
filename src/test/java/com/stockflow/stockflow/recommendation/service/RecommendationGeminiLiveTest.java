package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.recommendation.config.RecommendationAiConfig;
import com.stockflow.stockflow.recommendation.dto.RecommendationAiRequest;
import com.stockflow.stockflow.recommendation.enums.RecommendationDataSource;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** 외부 호출을 명시적으로 허용한 환경에서만 가상 추천 한 건으로 Gemini 연동을 확인한다. */
@EnabledIfEnvironmentVariable(named = "RUN_GEMINI_LIVE", matches = "true")
class RecommendationGeminiLiveTest {

    @Test
    void rendersVerifiedExplanationFromGemini() {
        // 실제 계정과 DB를 사용하지 않고 운영 코드의 클라이언트와 검증기를 연결한다.
        new ApplicationContextRunner()
                .withInitializer(context -> context.getBeanFactory()
                        .setConversionService(new ApplicationConversionService()))
                .withPropertyValues("stockflow.ai.enabled=${AI_ENABLED:false}",
                        "stockflow.ai.api-key=${GEMINI_API_KEY:}",
                        "stockflow.ai.model=${GEMINI_MODEL:}",
                        "stockflow.ai.timeout=${AI_TIMEOUT:10s}")
                .withBean(ObjectMapper.class, () -> JsonMapper.builder().build())
                .withUserConfiguration(RecommendationAiConfig.class, RecommendationAiClient.class,
                        RecommendationAiExplanationRenderer.class, RecommendationAiValidator.class)
                .run(context -> {
                    // 예상 소비 15 + 안전재고 2 - 가용재고 2 = 15개를 12개 단위로 올린다.
                    RecommendationAiRequest request = new RecommendationAiRequest(
                            24, InventoryUnit.EA, RecommendationDataSource.STORE_HISTORY, 2,
                            BigDecimal.valueOf(15), BigDecimal.valueOf(2), BigDecimal.valueOf(2),
                            (short) 3, 1, 12, List.of());
                    String explanation = context.getBean(RecommendationAiClient.class).explain(1L, request);
                    assertThat(explanation).contains("권장 추가 발주량은 24개입니다.");
                });
    }
}
