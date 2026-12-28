package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.openai.errors.OpenAIIoException;
import java.io.InterruptedIOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** 실제로 30초를 기다리지 않고 차단과 단일 복구 요청의 경계를 확인한다. */
class RecommendationAiGuardTest {
    private final AtomicLong nanos = new AtomicLong();
    private final RecommendationAiGuard guard = new RecommendationAiGuard(nanos::get);

    @Test
    void sharedBudgetRejectionPreservesFailuresAndReleasesSlots() {
        timeout();
        timeout();
        for (int i=0;i<5;i++) {
            assertThat(guard.execute(2, () -> {
                throw new OpenAIIoException("기록하면 안 되는 원문",
                        new com.stockflow.stockflow._core.ai.AiBudgetDenied());
            })).isNull();
        }
        // 공유 예산 거절이 기존 두 번의 장애를 초기화하거나 호출 자리를 점유하면 안 된다.
        timeout();
        assertBlocked(2);
        nanos.set(TimeUnit.SECONDS.toNanos(30));
        assertThat(guard.execute(2, () -> {
            throw new com.stockflow.stockflow._core.ai.AiBudgetDenied();
        })).isNull();
        // 미전송 복구 확인은 30초를 다시 기다리게 하거나 회로를 닫지 않는다.
        assertThat(guard.execute(2, () -> "recovered")).isEqualTo("recovered");
    }

    /** 응답 시간 초과와 일반 통신 중단을 구분하고 SDK 예외 원문은 출력하지 않는다. */
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void doesNotLabelOrdinaryInterruptionAsTimeout(CapturedOutput output) {
        assertThat(guard.execute(1, () -> {
            throw new OpenAIIoException("mock-sdk-error", new InterruptedIOException("interrupted"));
        })).isNull();
        assertThat(output.getAll()).contains("outcome=CONNECTION_ERROR")
                .doesNotContain("outcome=TIMEOUT", "mock-sdk-error");
    }

    @Test
    void limitsEachStoreIndependentlyAndReleasesSlots() throws Exception {
        CountDownLatch started = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<String> first = pool.submit(() -> hold(1, started, release));
            Future<String> second = pool.submit(() -> hold(1, started, release));
            try {
                assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
                // 한 점포의 반복 거절이 다른 점포의 회로를 열지 않아야 한다.
                for (int attempt = 0; attempt < 3; attempt++) {
                    assertBlocked(1);
                }
                assertThat(guard.execute(2, () -> "ok")).isEqualTo("ok");
            } finally {
                release.countDown();
            }
            assertThat(first.get()).isEqualTo("ok");
            assertThat(second.get()).isEqualTo("ok");
            assertThat(guard.execute(1, () -> "ok")).isEqualTo("ok");
        }
    }

    @Test
    void permitsOneProbeAtThirtySecondsAndIgnoresOldSuccess() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            Future<String> old = pool.submit(() -> hold(1, started, release));
            try {
                assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
                timeout();
                timeout();
                timeout();
            } finally {
                release.countDown();
            }
            assertThat(old.get()).isEqualTo("ok");
        }
        // 회로가 열리기 전 시작한 요청의 늦은 성공으로 차단이 풀리면 안 된다.
        nanos.set(TimeUnit.SECONDS.toNanos(30) - 1);
        assertBlocked(2);
        nanos.incrementAndGet();
        assertThat(guard.execute(2, () -> {
            assertBlocked(3);
            return "recovered";
        })).isEqualTo("recovered");
        assertThat(guard.execute(3, () -> "ok")).isEqualTo("ok");
    }

    @Test
    void resetsConsecutiveFailuresAndReopensAfterFailedProbe() {
        timeout();
        timeout();
        assertThat(guard.execute(1, () -> "ok")).isEqualTo("ok");
        timeout();
        timeout();
        timeout();
        assertBlocked(2);
        nanos.addAndGet(TimeUnit.SECONDS.toNanos(30));
        timeout();
        assertBlocked(2);
        nanos.addAndGet(TimeUnit.SECONDS.toNanos(30));
        assertThat(guard.execute(1, () -> "ok")).isEqualTo("ok");
    }

    private void assertBlocked(long storeId) {
        assertThat(guard.execute(storeId, () -> {
            throw new AssertionError("제한 중 모델을 호출했습니다.");
        })).isNull();
    }

    private void timeout() {
        AtomicLong calls = new AtomicLong();
        assertThat(guard.execute(2, () -> {
            calls.incrementAndGet();
            throw new IllegalStateException(new TimeoutException());
        })).isNull();
        assertThat(calls.get()).isOne();
    }

    private String hold(long storeId, CountDownLatch started, CountDownLatch release) {
        return guard.execute(storeId, () -> {
            started.countDown();
            try {
                if (!release.await(10, TimeUnit.SECONDS)) {
                    throw new AssertionError("호출 제한 확인 시간 초과");
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new AssertionError(exception);
            }
            return "ok";
        });
    }
}
