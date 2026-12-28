package com.stockflow.stockflow._core.ai;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.json.JsonMapper;

/** 로컬 대역만 호출하여 전송 직전 거절·실측 정산·실패 계수를 확인한다. */
class AiBudgetHttpTransportTest {
    private HttpServer server;
    private final AtomicInteger calls=new AtomicInteger();
    private final ProjectAiBudget budget=mock(ProjectAiBudget.class);
    private final ProjectAiBudget.Reservation reservation=new ProjectAiBudget.Reservation("test","attempt",0,Long.MAX_VALUE);

    @AfterEach void stop() { if(server!=null) server.stop(0); }

    @Test
    void quotaRejectionNeverSendsHttpRequest() throws Exception {
        Request request=server(200,"{}");
        when(budget.reserve(any(),anyLong())).thenThrow(new AiBudgetDenied());
        try(var transport=transport()) {
            assertThatThrownBy(() -> transport.execute(request,ProjectAiBudget.Feature.RECOMMENDATION))
                    .isInstanceOf(AiBudgetDenied.class);
        }
        assertThat(calls).hasValue(0);
        verify(budget,never()).settle(any(),any());
    }

    @Test
    void actualTransportSettlesUsageWithoutConsumingResponse() throws Exception {
        String body="{\"usage\":{\"prompt_tokens\":50},\"choices\":[]}";
        Request request=server(200,body);
        when(budget.reserve(any(),anyLong())).thenReturn(reservation);
        try(var transport=transport(); var response=transport.execute(request,ProjectAiBudget.Feature.RECOMMENDATION)) {
            assertThat(response.body().string()).isEqualTo(body);
        }
        verify(budget).reserve(ProjectAiBudget.Feature.RECOMMENDATION,AiBudgetHttpTransport.inputUpperBound(request));
        verify(budget).settle(reservation,50L);
        verify(budget).confirm(reservation);
        assertThat(calls).hasValue(1);
    }

    @Test
    void redisFailureAfterConnectingStillPreventsHttpSend() throws Exception {
        Request request=server(200,"{}");
        when(budget.reserve(any(),anyLong())).thenReturn(reservation);
        doThrow(new AiBudgetDenied()).when(budget).confirm(reservation);
        try(var transport=transport()) {
            assertThatThrownBy(() -> transport.execute(request,ProjectAiBudget.Feature.RECOMMENDATION))
                    .isInstanceOf(AiBudgetDenied.class);
        }
        assertThat(calls).hasValue(0);
    }

    @Test
    void springAiPreservesQuotaRejectionCauseWithoutSending() throws Exception {
        Request request=server(200,"{}");
        when(budget.reserve(any(),anyLong())).thenThrow(new AiBudgetDenied());
        try(var transport=transport()) {
            var options=org.springframework.ai.openai.OpenAiChatOptions.builder()
                    .baseUrl(request.url().resolve("/").toString()).apiKey("test-only").model("test-model")
                    .maxRetries(0).timeout(Duration.ofSeconds(2)).build();
            var model=org.springframework.ai.openai.OpenAiChatModel.builder().options(options)
                    .httpClientBuilderCustomizer(builder -> builder.interceptor(chain ->
                            transport.execute(chain.request(),ProjectAiBudget.Feature.RECOMMENDATION))).build();
            assertThatThrownBy(() -> org.springframework.ai.chat.client.ChatClient.create(model)
                    .prompt().user("합성 검증").call().content())
                    .satisfies(error -> {
                        Throwable cause=error;
                        while(cause.getCause()!=null) cause=cause.getCause();
                        assertThat(cause).isInstanceOf(AiBudgetDenied.class);
                    });
        }
        assertThat(calls).hasValue(0);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void failedHttpAndExplicitRetryEachReserveWithoutLoggingPrivateBody(CapturedOutput output) throws Exception {
        Request request=server(429,"PRIVATE_PROVIDER_BODY");
        when(budget.reserve(any(),anyLong())).thenReturn(reservation);
        try(var transport=transport()) {
            for(int i=0;i<2;i++) {
                try(var response=transport.execute(request,ProjectAiBudget.Feature.RECOMMENDATION)) {
                    assertThat(response.code()).isEqualTo(429);
                }
            }
        }
        assertThat(calls).hasValue(2);
        verify(budget,times(2)).reserve(eq(ProjectAiBudget.Feature.RECOMMENDATION),anyLong());
        verify(budget,times(2)).settle(reservation,null);
        assertThat(output.getAll()).contains("httpStatus=429","outcome=HTTP_ERROR")
                .doesNotContain("PRIVATE_PROVIDER_BODY","PRIVATE_API_KEY","PRIVATE_PROMPT");
    }

    private AiBudgetHttpTransport transport() {
        return new AiBudgetHttpTransport(budget,JsonMapper.builder().build(),Duration.ofSeconds(2));
    }

    @Test
    void internalHttpFollowUpReservesAnotherAttempt() throws Exception {
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/chat/completions",exchange -> {
            exchange.getRequestBody().readAllBytes();
            int attempt=calls.incrementAndGet();
            byte[] body="{}".getBytes(StandardCharsets.UTF_8);
            if(attempt==1) exchange.getResponseHeaders().set("Retry-After","0");
            exchange.sendResponseHeaders(attempt==1 ? 503 : 200,body.length);
            try(var stream=exchange.getResponseBody()) { stream.write(body); }
        });
        server.start();
        var retry=new ProjectAiBudget.Reservation("test","retry",0,Long.MAX_VALUE);
        when(budget.reserve(any(),anyLong())).thenReturn(reservation,retry);
        Request request=new Request.Builder().url("http://127.0.0.1:"+server.getAddress().getPort()+"/chat/completions")
                .post(RequestBody.create("{}",MediaType.get("application/json"))).build();
        try(var transport=transport(); var response=transport.execute(request,ProjectAiBudget.Feature.RECOMMENDATION)) {
            assertThat(response.code()).isEqualTo(200);
        }
        assertThat(calls).hasValue(2);
        verify(budget,times(2)).reserve(eq(ProjectAiBudget.Feature.RECOMMENDATION),anyLong());
        verify(budget).confirm(reservation);
        verify(budget).confirm(retry);
    }

    private Request server(int status,String body) throws Exception {
        server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/chat/completions",exchange -> {
            exchange.getRequestBody().readAllBytes();
            calls.incrementAndGet();
            byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status,bytes.length);
            try(var stream=exchange.getResponseBody()) { stream.write(bytes); }
        });
        server.start();
        return new Request.Builder().url("http://127.0.0.1:"+server.getAddress().getPort()+"/chat/completions")
                .header("Authorization","Bearer PRIVATE_API_KEY")
                .post(RequestBody.create("{\"messages\":[{\"role\":\"user\",\"content\":\"PRIVATE_PROMPT\"}]}",
                        MediaType.get("application/json"))).build();
    }
}
