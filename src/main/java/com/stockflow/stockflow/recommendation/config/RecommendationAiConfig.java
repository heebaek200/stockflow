package com.stockflow.stockflow.recommendation.config;

import com.stockflow.stockflow._core.ai.AiBudgetConfiguration;
import com.stockflow.stockflow._core.ai.AiBudgetHttpTransport;
import com.stockflow.stockflow._core.ai.ProjectAiBudget;
import java.time.Duration;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * 발주 추천 설명에 사용할 Gemini 연결을 설정한다.
 *
 * AI 기능을 명시적으로 활성화한 경우에만 ChatClient를 생성한다.
 * 비활성화 환경에서는 외부 API 키가 없어도 서버가 실행된다.
 */
@Configuration(proxyBeanMethods = false)
@Import(AiBudgetConfiguration.class)
@ConditionalOnProperty(
        prefix = "stockflow.ai",
        name = "enabled",
        havingValue = "true"
)
public class RecommendationAiConfig {

    // Gemini가 제공하는 OpenAI 호환 API 주소만 사용한다.
    // 사용자 요청으로 외부 호출 주소를 변경할 수 없도록 고정한다.
    private static final String GEMINI_BASE_URL =
            "https://generativelanguage.googleapis.com/v1beta/openai/";

    /**
     * 발주 추천 설명 전용 ChatClient를 생성한다.
     * 인증 정보와 모델 설정은 서버 환경변수에서 가져온다.
     */
    @Bean
    public ChatClient recommendationChatClient(
            @Value("${stockflow.ai.api-key}") String apiKey,
            @Value("${stockflow.ai.model}") String model,
            @Value("${stockflow.ai.timeout}") Duration timeout,
            AiBudgetHttpTransport transport) {

        // AI를 활성화했는데 인증 정보가 누락된 경우 잘못된 설정을 알린다.
        // 오류 메시지에는 실제 API 키를 포함하지 않는다.
        if (apiKey.isBlank()) {
            throw new IllegalStateException(
                    "AI 활성화 시 GEMINI_API_KEY 설정이 필요합니다.");
        }

        // 모델을 임의로 선택하지 않도록 설정 여부를 검사한다.
        if (model.isBlank()) {
            throw new IllegalStateException(
                    "AI 활성화 시 GEMINI_MODEL 설정이 필요합니다.");
        }

        // 유효하지 않은 요청 제한 시간을 거절한다.
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalStateException(
                    "AI_TIMEOUT은 0보다 커야 합니다.");
        }

        // Gemini 연결 정보와 외부 요청 제한 시간을 설정한다.
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .baseUrl(GEMINI_BASE_URL)
                .apiKey(apiKey)
                .model(model)
                .timeout(timeout)

                // 외부 장애 발생 시 반복 호출로 인한 지연과 비용을 방지한다.
                .maxRetries(0)
                .build();

        // Gemini의 OpenAI 호환 API를 사용하는 채팅 모델을 생성한다.
        OpenAiChatModel chatModel = OpenAiChatModel.builder()
                .options(options)
                .httpClientBuilderCustomizer(builder -> builder.interceptor(chain ->
                        transport.execute(chain.request(), ProjectAiBudget.Feature.RECOMMENDATION)))
                .build();

        // 대화 기억과 외부 작업 도구를 등록하지 않는다.
        // 추천 요청마다 독립적인 프롬프트를 사용한다.
        return ChatClient.create(chatModel);
    }
}
