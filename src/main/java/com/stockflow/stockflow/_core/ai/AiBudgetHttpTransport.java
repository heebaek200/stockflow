package com.stockflow.stockflow._core.ai;

import java.io.IOException;
import java.time.Duration;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okio.Buffer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.ObjectMapper;

/** 실제 HTTP 전송 시도마다 프로젝트 공유 예산을 적용한다. */
public final class AiBudgetHttpTransport implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(AiBudgetHttpTransport.class);
    private final ProjectAiBudget budget;
    private final ObjectMapper json;
    private final OkHttpClient client;

    public AiBudgetHttpTransport(ProjectAiBudget budget, ObjectMapper json, Duration timeout) {
        this.budget = budget;
        this.json = json;
        this.client = new OkHttpClient.Builder().retryOnConnectionFailure(false)
                .followRedirects(false).followSslRedirects(false)
                .callTimeout(timeout).connectTimeout(timeout).readTimeout(timeout).writeTimeout(timeout).build();
    }

    public Response execute(Request request, ProjectAiBudget.Feature feature) throws IOException {
        return execute(request,feature,() -> {},() -> {});
    }

    /** 번역 작업은 모든 실제 시도에서 승인·소유권을 확인하고 작업별 시도 횟수도 함께 기록한다. */
    public Response execute(Request request, ProjectAiBudget.Feature feature,Runnable beforeAttempt,Runnable beforeSend) throws IOException {
        // 연결 실패에도 예약을 남기도록 연결 직전에 첫 시도를 예약한다.
        long upperBound = inputUpperBound(request);
        var first = budget.reserve(feature, upperBound);
        beforeAttempt.run();
        var attempts = new java.util.concurrent.atomic.AtomicInteger();
        // OkHttp 내부 추가 전송도 네트워크 경계에서 개별 예약한다.
        var guarded = client.newBuilder().addNetworkInterceptor(chain -> {
            boolean initial=attempts.getAndIncrement()==0;
            var reservation = initial ? first : budget.reserve(feature, upperBound);
            if(!initial) beforeAttempt.run();
            beforeSend.run();
            budget.confirm(reservation);
            try {
                Response response = chain.proceed(chain.request());
                budget.settle(reservation, inputUsage(response));
                log.info("AI 외부 호출 feature={} httpStatus={} outcome={}", feature, response.code(),
                        response.isSuccessful() ? "SUCCESS" : "HTTP_ERROR");
                return response;
            } catch (IOException failure) {
                log.warn("AI 외부 호출 feature={} outcome={}", feature,
                        failure instanceof java.io.InterruptedIOException ? "TIMEOUT_OR_INTERRUPTED" : "CONNECTION_ERROR");
                throw failure;
            }
        }).build();
        // SDK 재시도도 execute에 다시 진입하므로 별도 예약을 소비한다.
        return guarded.newCall(request).execute();
    }

    /** 텍스트 전용 JSON 전체의 UTF-8 바이트 수를 보수적인 입력 상한으로 사용한다. */
    static long inputUpperBound(Request request) throws IOException {
        if (request.body() == null || request.body().isOneShot() || request.body().isDuplex()) {
            throw new AiBudgetDenied();
        }
        Buffer buffer = new Buffer();
        request.body().writeTo(buffer);
        return Math.max(1, buffer.size());
    }

    private Long inputUsage(Response response) {
        try {
            var value = json.readTree(response.peekBody(1024 * 1024).string()).path("usage").path("prompt_tokens");
            return value.isIntegralNumber() && value.canConvertToLong() && value.asLong() > 0 ? value.asLong() : null;
        } catch (Exception missing) {
            // 오류 본문·예외 메시지는 기록하지 않는다. 사용량 미확인 시 예약을 유지한다.
            return null;
        }
    }

    @Override public void close() {
        client.dispatcher().executorService().shutdown();
        client.connectionPool().evictAll();
    }
}
