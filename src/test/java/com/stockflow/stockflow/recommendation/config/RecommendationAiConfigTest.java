package com.stockflow.stockflow.recommendation.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.recommendation.dto.RecommendationAiResponse;
import com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** 실제 키나 Gemini 호출 없이 클라이언트 등록 조건과 Spring AI의 응답 변환을 검증한다. */
class RecommendationAiConfigTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withBean(org.springframework.data.redis.core.StringRedisTemplate.class,
                    () -> org.mockito.Mockito.mock(org.springframework.data.redis.core.StringRedisTemplate.class))
            .withPropertyValues("stockflow.ai.budget.project-id=test-project")
            .withInitializer(application -> application.getBeanFactory()
                    .setConversionService(new ApplicationConversionService()))
            .withUserConfiguration(RecommendationAiConfig.class);

    @Test
    void disabledDoesNotRequireCredentials() {
        context.withPropertyValues("stockflow.ai.enabled=false")
                .run(application -> assertThat(application).hasNotFailed().doesNotHaveBean(ChatClient.class));
    }

    @Test
    void registersNamedClientWithoutCallingGemini() {
        enabled("test-only", "test-model", "10s").run(application ->
                assertThat(application).hasNotFailed().hasSingleBean(ChatClient.class)
                        .hasBean("recommendationChatClient"));
    }

    @Test
    void requiresProjectIdentityAndValidBudgetAllocation() {
        enabled("test-only", "test-model", "10s")
                .withPropertyValues("stockflow.ai.budget.project-id=")
                .run(application -> assertThat(application.getStartupFailure())
                        .hasStackTraceContaining("GEMINI_PROJECT_ID"));
        enabled("test-only", "test-model", "10s")
                .withPropertyValues("stockflow.ai.budget.translation-rpm=15")
                .run(application -> assertThat(application.getStartupFailure())
                        .hasStackTraceContaining("기능별 배분"));
    }

    @Test
    void bindsApprovedDefaultsAndEnvironmentOverrides() {
        enabled("test-only", "test-model", "10s")
                .run(application -> {
                    var limits=application.getBean(com.stockflow.stockflow._core.ai.AiBudgetProperties.class);
                    assertThat(limits.projectRpm()).isEqualTo(15);
                    assertThat(limits.projectRpd()).isEqualTo(500);
                    assertThat(limits.projectInputTpm()).isEqualTo(250000);
                    assertThat(limits.translationRpm()).isEqualTo(10);
                    assertThat(limits.translationRpd()).isEqualTo(400);
                    assertThat(limits.translationInputTpm()).isEqualTo(200000);
                    assertThat(limits.recommendationRpm()).isEqualTo(5);
                    assertThat(limits.recommendationRpd()).isEqualTo(100);
                    assertThat(limits.recommendationInputTpm()).isEqualTo(50000);
                });
        enabled("test-only", "test-model", "10s")
                .withPropertyValues("stockflow.ai.budget.translation-rpm=8")
                .run(application -> assertThat(application.getBean(
                        com.stockflow.stockflow._core.ai.AiBudgetProperties.class).translationRpm()).isEqualTo(8));
    }

    @Test
    void rejectsMissingKeyOrModelWhenEnabled() {
        enabled("", "test-model", "10s").run(application ->
                assertThat(application.getStartupFailure()).hasRootCauseInstanceOf(IllegalStateException.class)
                        .hasStackTraceContaining("GEMINI_API_KEY"));
        enabled("test-only", "", "10s").run(application ->
                assertThat(application.getStartupFailure()).hasRootCauseInstanceOf(IllegalStateException.class)
                        .hasStackTraceContaining("GEMINI_MODEL"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0s", "-1s"})
    void rejectsNonPositiveTimeout(String timeout) {
        enabled("test-only", "test-model", timeout).run(application ->
                assertThat(application.getStartupFailure()).hasRootCauseInstanceOf(IllegalStateException.class)
                        .hasStackTraceContaining("AI_TIMEOUT"));
    }

    @Test
    void mapsModelJsonIntoStructuredResponse() {
        // 모델의 네트워크 경계만 대체하고 실제 ChatClient와 레코드 변환기를 사용한다.
        ChatModel model = prompt -> new ChatResponse(List.of(new Generation(new AssistantMessage("""
                {"recommendedQuantity":24,"unit":"EA","sourceType":"STORE_HISTORY","warnings":[],
                "parts":["RESULT","SOURCE","DEMAND","AVAILABLE_STOCK","SAFETY_STOCK"]}
                """))));
        RecommendationAiResponse response = ChatClient.create(model).prompt()
                .user("검증용 추천 근거의 순서를 선택하세요.")
                .call().entity(RecommendationAiResponse.class);
        assertThat(response).isNotNull();
        assertThat(response.recommendedQuantity()).isEqualTo(24L);
        assertThat(response.warnings()).isEmpty();
        assertThat(response.parts()).containsExactly(RecommendationExplanationPart.RESULT,
                RecommendationExplanationPart.SOURCE, RecommendationExplanationPart.DEMAND,
                RecommendationExplanationPart.AVAILABLE_STOCK, RecommendationExplanationPart.SAFETY_STOCK);
    }

    private ApplicationContextRunner enabled(String key, String model, String timeout) {
        return context.withPropertyValues("stockflow.ai.enabled=true", "stockflow.ai.api-key=" + key,
                "stockflow.ai.model=" + model, "stockflow.ai.timeout=" + timeout);
    }
}
