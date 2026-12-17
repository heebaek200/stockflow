package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.recommendation.dto.RecommendationAiRequest;
import com.stockflow.stockflow.recommendation.enums.RecommendationDataSource;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.json.JsonMapper;

/** 로컬 HTTP 서버로 외부 장애 시 재시도 없이 설명 생성을 생략하는지 확인한다. */
@ExtendWith(OutputCaptureExtension.class)
class RecommendationAiHttpTest {
    private final AtomicInteger attempts = new AtomicInteger();
    private final CountDownLatch release = new CountDownLatch(1);
    private final RecommendationAiRequest request = new RecommendationAiRequest(
            24, InventoryUnit.EA, RecommendationDataSource.STORE_HISTORY, 2,
            BigDecimal.valueOf(15), BigDecimal.valueOf(2), BigDecimal.valueOf(2),
            (short) 3, 1, 12, List.of());
    private HttpServer server;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    }

    @AfterEach
    void stop() {
        release.countDown();
        server.stop(0);
    }

    @ParameterizedTest
    @ValueSource(ints = {429, 503})
    void rejectsProviderErrorsWithoutRetry(int status) {
        serve(status);
        assertThat(client(Duration.ofSeconds(5)).explain(1L, request)).isNull();
        assertThat(attempts.get()).isOne();
    }

    /** 연속 장애 3회 뒤 네 번째 요청은 네트워크에 도달하지 않아야 한다. */
    @ParameterizedTest
    @ValueSource(ints = {429, 503})
    void opensCircuitAndLogsOnlyOutcome(int status, CapturedOutput output) {
        serve(status);
        RecommendationAiClient client = client(Duration.ofSeconds(5));
        for (int index = 0; index < 4; index++) {
            assertThat(client.explain(1L, request)).isNull();
        }
        assertThat(attempts.get()).isEqualTo(3);
        assertThat(output.getAll()).contains("outcome=CIRCUIT_OPEN", "elapsedMs=",
                        status == 429 ? "outcome=RATE_LIMIT" : "outcome=SERVER_ERROR")
                .doesNotContain("mock-provider-error", "test-only", "expectedCoverageConsumption");
    }

    @Test
    void stopsWaitingBeforeDelayedResponse(CapturedOutput output) {
        serve(0);
        RecommendationAiClient client = client(Duration.ofSeconds(1));
        long start = System.nanoTime();
        assertThat(client.explain(1L, request)).isNull();
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);
        assertThat(attempts.get()).isOne();
        assertThat(elapsed).isBetween(Duration.ofMillis(750), Duration.ofSeconds(5));
        // 실제 SDK의 응답 제한 시간 초과를 일반 연결 장애와 구분한다.
        assertThat(output.getAll()).contains("outcome=TIMEOUT", "elapsedMs=");
    }

    private void serve(int status) {
        server.createContext("/v1beta/openai/chat/completions", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                attempts.incrementAndGet();
                if (status == 0) {
                    // 응답 헤더 전송 전 대기해 SDK의 실제 타임아웃을 유도한다.
                    try {
                        release.await(8, TimeUnit.SECONDS);
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                    }
                    return;
                }
                byte[] error = "{\"error\":{\"message\":\"mock-provider-error\"}}"
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, error.length);
                exchange.getResponseBody().write(error);
            }
        });
        server.start();
    }

    private RecommendationAiClient client(Duration timeout) {
        // 로컬 전용 주소와 가짜 키만 사용한다. 실제 Gemini 설정은 읽지 않는다.
        OpenAiChatOptions options = OpenAiChatOptions.builder()
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/v1beta/openai/")
                .model("test-model").apiKey("test-only").timeout(timeout).maxRetries(0).build();
        OpenAiChatModel model = OpenAiChatModel.builder().options(options).build();
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("recommendationChatClient", ChatClient.create(model));
        return new RecommendationAiClient(beans.getBeanProvider(ChatClient.class),
                JsonMapper.builder().build(),
                new RecommendationAiExplanationRenderer(new RecommendationAiValidator()));
    }
}
