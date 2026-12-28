package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.recommendation.dto.RecommendationAiRequest;
import com.stockflow.stockflow.recommendation.enums.RecommendationDataSource;
import com.stockflow.stockflow.recommendation.enums.RecommendationWarning;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import tools.jackson.databind.json.JsonMapper;

/** 외부 통신 없이 Spring AI의 응답 변환부터 서버 문장 생성까지 확인한다. */
class RecommendationAiClientTest {
    private static final String VALID = """
            {"recommendedQuantity":24,"unit":"EA","sourceType":"STORE_HISTORY","warnings":[],
             "parts":["RESULT","SOURCE","DEMAND","AVAILABLE_STOCK","SAFETY_STOCK"]}
            """;
    private final RecommendationAiRequest request = new RecommendationAiRequest(
            24, InventoryUnit.EA, RecommendationDataSource.STORE_HISTORY, 2,
            BigDecimal.valueOf(15), BigDecimal.valueOf(2), BigDecimal.valueOf(2),
            (short) 3, 1, 12, List.of());

    @Test
    void disabledClientSkipsExplanation() {
        assertThat(client(null).explain(1L, request)).isNull();
    }
    @Test
    void exposesOnlyValidatedEffectiveCompositionForSnapshotStorage() {
        var generated=client(reply(VALID)).explainWithParts(1L,request);
        assertThat(generated.parts()).containsExactly(
                com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart.RESULT,
                com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart.SOURCE,
                com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart.DEMAND,
                com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart.AVAILABLE_STOCK,
                com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart.SAFETY_STOCK,
                com.stockflow.stockflow.recommendation.enums.RecommendationExplanationPart.ORDER_RULE);
        assertThat(client(reply(VALID.replace("24","25"))).explainWithParts(1L,request)).isNull();
    }

    @Test
    void suppliesMissingOrderRuleForPositiveQuantity() {
        // 추가 필요량 15개를 12개 단위로 올려 24개가 된 근거를 모델이 생략해도 표시한다.
        assertThat(client(reply(VALID)).explain(1L, request))
                .startsWith("권장 추가 발주량은 24개입니다.")
                .containsOnlyOnce("최소 주문량 1개").containsOnlyOnce("발주 단위 12개");
    }

    /** 숫자가 실제 Enum 선언 순서와 일치해도 문자열 계약을 위반하면 설명을 폐기한다. */
    @ParameterizedTest
    @ValueSource(strings = {"unit", "sourceType", "parts", "combined"})
    void rejectsEnumOrdinals(String field) {
        String body = switch (field) {
            case "unit" -> VALID.replace("\"EA\"", "0");
            case "sourceType" -> VALID.replace("\"STORE_HISTORY\"", "0");
            case "parts" -> VALID.replace("\"RESULT\"", "5");
            case "combined" -> """
                    {"recommendedQuantity":24,"unit":0,"sourceType":0,"warnings":[],"parts":[5,0,1,2,3]}
                    """;
            default -> throw new AssertionError(field);
        };
        assertThat(client(reply(body)).explain(1L, request)).isNull();
    }

    @Test
    void rejectsNumericWarningEvenWhenItMatchesServerWarning() {
        RecommendationAiRequest area = new RecommendationAiRequest(
                24, InventoryUnit.EA, RecommendationDataSource.AREA_REFERENCE, 2,
                BigDecimal.valueOf(15), BigDecimal.valueOf(2), BigDecimal.valueOf(2),
                (short) 3, 1, 12, List.of(RecommendationWarning.AREA_ESTIMATE));
        String body = VALID.replace("STORE_HISTORY", "AREA_REFERENCE")
                .replace("[]", "[\"AREA_ESTIMATE\"]");
        // 경고의 내용과 개수를 유지한 채 JSON 타입만 바꿔 비교한다.
        assertThat(client(reply(body)).explain(1L, area)).isNotBlank();
        assertThat(client(reply(body.replace("\"AREA_ESTIMATE\"", "0"))).explain(1L, area)).isNull();
    }

    @Test
    void rejectsChangedQuantity() {
        assertThat(client(reply(VALID.replace("24", "36"))).explain(1L, request)).isNull();
    }

    /** 정수 변환 과정에서 잘못된 값이 서버의 확정 수량과 같아지는 경우도 거절한다. */
    @ParameterizedTest
    @ValueSource(strings = {"24.9", "\"24\"", "36,\"recommendedQuantity\":24"})
    void rejectsMalformedQuantityBeforeConversion(String quantity) {
        String body = VALID.replace("24", quantity);
        assertThat(client(reply(body)).explain(1L, request)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "mock-invalid-json", "{}", "{\"parts\":[\"UNKNOWN\"]}"})
    void discardsInvalidResponse(String body) {
        assertThat(client(reply(body)).explain(1L, request)).isNull();
    }

    @Test
    void timeoutDoesNotEscapeClient() {
        ChatModel model = prompt -> {
            throw new IllegalStateException(new TimeoutException("mock-timeout"));
        };
        assertThat(client(model).explain(1L, request)).isNull();
    }

    /** 실패 후에도 네 호출이 동시에 가능하고, 초과 요청은 모델을 호출하지 않아야 한다. */
    @Test
    void skipsExcessCallsAndReleasesCapacityAfterFailureAndSuccess() throws Exception {
        CountDownLatch started = new CountDownLatch(4);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        RecommendationAiClient client = client(prompt -> {
            int attempt = calls.incrementAndGet();
            if (attempt == 1) {
                throw new IllegalStateException(new TimeoutException("mock-timeout"));
            }
            // 앞선 호출 네 건을 유지한 상태에서 초과 요청을 보낸다.
            if (attempt <= 5) {
                started.countDown();
                try {
                    if (!release.await(15, TimeUnit.SECONDS)) {
                        throw new AssertionError("대기 중인 모델 호출이 해제되지 않았습니다.");
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(exception);
                }
            }
            return new ChatResponse(List.of(new Generation(new AssistantMessage(VALID))));
        });

        assertThat(client.explain(1L, request)).isNull();
        try (ExecutorService workers = Executors.newFixedThreadPool(5)) {
            List<Future<String>> running = new ArrayList<>();
            try {
                for (int index = 0; index < 4; index++) {
                    long storeId = index < 2 ? 1L : 2L;
                    running.add(workers.submit(() -> client.explain(storeId, request)));
                }
                assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
                Future<String> excess = workers.submit(() -> client.explain(3L, request));
                assertThat(excess.get(2, TimeUnit.SECONDS)).isNull();
                assertThat(calls.get()).isEqualTo(5);
            } finally {
                release.countDown();
            }
            for (Future<String> result : running) {
                assertThat(result.get(5, TimeUnit.SECONDS)).isNotBlank();
            }
        }
        // 호출이 끝나면 다른 요청에서 다시 설명을 생성할 수 있다.
        assertThat(client.explain(1L, request)).isNotBlank();
        assertThat(calls.get()).isEqualTo(6);
    }

    private ChatModel reply(String body) {
        return prompt -> new ChatResponse(List.of(new Generation(new AssistantMessage(body))));
    }

    private RecommendationAiClient client(ChatModel model) {
        // 모델 응답만 대체하고 실제 검증기와 렌더러를 사용한다.
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        if (model != null) {
            beans.registerSingleton("recommendationChatClient", ChatClient.create(model));
        }
        return new RecommendationAiClient(beans.getBeanProvider(ChatClient.class),
                JsonMapper.builder().build(),
                new RecommendationAiExplanationRenderer(new RecommendationAiValidator()));
    }
}
