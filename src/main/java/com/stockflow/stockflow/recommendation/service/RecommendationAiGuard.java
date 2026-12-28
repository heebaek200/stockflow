package com.stockflow.stockflow.recommendation.service;

import com.openai.errors.OpenAIIoException;
import com.openai.errors.OpenAIServiceException;
import com.stockflow.stockflow._core.ai.AiBudgetDenied;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 발주 추천 AI 호출의 동시 실행 수와 외부 장애 상태를 관리한다.
 *
 * 점포별 호출 수만 관리하며 추천 데이터와 사용자 정보는 보관하지 않는다.
 * 외부 API 호출 중에는 동기화 잠금을 유지하지 않는다.
 */
final class RecommendationAiGuard {

    private static final Logger log =
            LoggerFactory.getLogger(RecommendationAiGuard.class);

    private static final int MAX_TOTAL_CALLS = 4;
    private static final int MAX_STORE_CALLS = 2;
    private static final int FAILURE_THRESHOLD = 3;

    // 연속 장애 발생 시 30초 동안 외부 호출을 차단한다.
    private static final long OPEN_NANOS =
            Duration.ofSeconds(30).toNanos();

    /** 외부 서비스의 장애 및 복구 상태를 구분한다. */
    private enum State {
        CLOSED,
        OPEN,
        HALF_OPEN
    }

    /** 운영 로그와 장애 집계에 사용할 처리 결과다. */
    private enum Outcome {
        SUCCESS,
        INVALID_RESPONSE,
        TIMEOUT,
        RATE_LIMIT,
        SERVER_ERROR,
        CONNECTION_ERROR,
        OTHER_ERROR,
        SHARED_BUDGET_LIMIT,
        STORE_LIMIT,
        GLOBAL_LIMIT,
        CIRCUIT_OPEN
    }

    /** 호출 시작 당시의 상태와 거절 사유를 보관한다. */
    private record Admission(long generation, Outcome rejection) {}

    // 현재 호출 중인 점포만 관리한다.
    private final Map<Long, Integer> activeByStore = new HashMap<>();

    // 시스템 시각 변경에 영향을 받지 않는 경과 시간 측정 기준이다.
    private final LongSupplier nanoTime;

    private State state = State.CLOSED;
    private int activeCalls;
    private int consecutiveFailures;
    private long openedAt;

    // 장애 이전 요청의 늦은 응답이 현재 상태를 변경하지 못하게 한다.
    private long generation;

    RecommendationAiGuard() {
        this(System::nanoTime);
    }

    /** 테스트에서 실제 30초를 기다리지 않고 시간 경계를 검증한다. */
    RecommendationAiGuard(LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
    }

    /**
     * 호출 가능 여부를 검사한 뒤 외부 AI 요청을 실행한다.
     * 제한 초과 또는 외부 장애 발생 시 기본 추천을 유지하도록 null을 반환한다.
     */
    String execute(long storeId, Supplier<String> operation) {

        long startedAt = nanoTime.getAsLong();

        // 전체 및 점포별 동시 호출 한도와 장애 상태를 확인한다.
        Admission admission = acquire(storeId);

        if (admission.rejection() != null) {
            recordOutcome(admission.rejection(), startedAt);
            return null;
        }

        Outcome outcome = Outcome.OTHER_ERROR;

        try {
            // 동기화 영역 밖에서 실행하여 다른 점포의 요청을 막지 않는다.
            String explanation = operation.get();

            if (explanation == null || explanation.isBlank()) {
                outcome = Outcome.INVALID_RESPONSE;
                return null;
            }

            outcome = Outcome.SUCCESS;
            return explanation;

        } catch (RuntimeException exception) {

            // 예외 원문에 포함될 수 있는 인증 정보와 외부 응답은 기록하지 않는다.
            outcome = classify(exception);
            return null;

        } finally {

            // 정상 응답과 예외 모두 호출 자리를 반환하고 장애 상태를 갱신한다.
            release(storeId, admission.generation(), outcome);
            recordOutcome(outcome, startedAt);
        }
    }

    /**
     * 전체 호출 수와 점포별 호출 수를 하나의 동기화 영역에서 검사한다.
     * 호출 한도를 초과하면 대기하지 않고 즉시 거절한다.
     */
    private synchronized Admission acquire(long storeId) {

        long now = nanoTime.getAsLong();

        // 복구 확인 요청이 실행 중이면 추가 요청은 허용하지 않는다.
        if (state == State.HALF_OPEN) {
            return new Admission(generation, Outcome.CIRCUIT_OPEN);
        }

        // 차단 시작 후 30초가 지나지 않았다면 외부 호출을 생략한다.
        if (state == State.OPEN && now - openedAt < OPEN_NANOS) {
            return new Admission(generation, Outcome.CIRCUIT_OPEN);
        }

        int storeCalls = activeByStore.getOrDefault(storeId, 0);

        // 특정 점포가 전체 호출 자리를 독점하는 것을 방지한다.
        if (storeCalls >= MAX_STORE_CALLS) {
            return new Admission(generation, Outcome.STORE_LIMIT);
        }

        // 서버 전체 동시 호출 한도를 검사한다.
        if (activeCalls >= MAX_TOTAL_CALLS) {
            return new Admission(generation, Outcome.GLOBAL_LIMIT);
        }

        // 30초가 지나면 최초 요청 한 건만 복구 확인용으로 허용한다.
        if (state == State.OPEN) {
            state = State.HALF_OPEN;
            log.info("발주 추천 AI 복구 확인 시작");
        }

        // 호출이 허용된 경우에만 전체 및 점포별 호출 수를 증가시킨다.
        activeCalls++;
        activeByStore.put(storeId, storeCalls + 1);

        return new Admission(generation, null);
    }

    /** 호출 자리를 반환하고 연속 장애 횟수와 복구 상태를 관리한다. */
    private synchronized void release(
            long storeId,
            long callGeneration,
            Outcome outcome) {

        activeCalls--;

        int remaining = activeByStore.get(storeId) - 1;

        // 진행 중인 요청이 없는 점포는 제거하여 메모리 누적을 방지한다.
        if (remaining == 0) {
            activeByStore.remove(storeId);
        } else {
            activeByStore.put(storeId, remaining);
        }

        // 차단 이전에 시작했던 요청은 현재 장애 상태에 영향을 주지 않는다.
        if (callGeneration != generation) {
            return;
        }

        // 공유 예산은 공급자 상태와 무관하다. 복구 시도도 실제 전송 전 거절이면 되돌린다.
        if (outcome == Outcome.SHARED_BUDGET_LIMIT) {
            if (state == State.HALF_OPEN) state = State.OPEN;
            return;
        }

        // 복구 확인은 검증된 정상 설명이 반환된 경우에만 성공한다.
        if (state == State.HALF_OPEN) {
            if (outcome == Outcome.SUCCESS) {
                state = State.CLOSED;
                consecutiveFailures = 0;
                generation++;
                log.info("발주 추천 AI 정상 복구");
            } else {
                openCircuit();
            }
            return;
        }

        // 정상 응답이면 연속 장애 횟수를 초기화한다.
        if (outcome == Outcome.SUCCESS) {
            consecutiveFailures = 0;
            return;
        }

        // 외부 서비스 장애만 차단 판단에 사용한다.
        // 출력 검증 실패는 전체 점포의 AI 호출을 차단하지 않는다.
        if (isProviderFailure(outcome)) {
            consecutiveFailures++;

            if (consecutiveFailures >= FAILURE_THRESHOLD) {
                openCircuit();
            }
        } else {
            consecutiveFailures = 0;
        }
    }

    /** 외부 호출을 차단하고 복구 대기 시간을 시작한다. */
    private void openCircuit() {
        state = State.OPEN;
        openedAt = nanoTime.getAsLong();
        consecutiveFailures = 0;
        generation++;

        log.warn("발주 추천 AI 외부 장애로 30초간 호출 차단");
    }

    /** 외부 서비스 장애로 집계할 예외 유형을 구분한다. */
    private boolean isProviderFailure(Outcome outcome) {
        return switch (outcome) {
            case TIMEOUT, RATE_LIMIT, SERVER_ERROR, CONNECTION_ERROR -> true;
            default -> false;
        };
    }

    /** Spring AI 및 OpenAI SDK가 감싼 원인 예외까지 확인한다. */
    private Outcome classify(RuntimeException exception) {

        Throwable cause = exception;
        boolean connectionError = false;

        // 예외 원인이 중첩된 경우에도 무한 순회를 방지한다.
        for (int depth = 0; cause != null && depth < 16; depth++) {

            if (cause instanceof AiBudgetDenied) {
                return Outcome.SHARED_BUDGET_LIMIT;
            }

            // 일반적인 소켓 및 HTTP 요청의 제한 시간 초과를 검사한다.
            // OpenAI SDK 내부에서 발생하는 InterruptedIOException도
            // 실제 타임아웃인 경우에만 시간 초과로 분류한다.
            if (cause instanceof SocketTimeoutException
                    || cause instanceof TimeoutException
                    || cause instanceof java.net.http.HttpTimeoutException
                    || (cause instanceof java.io.InterruptedIOException
                    && "timeout".equalsIgnoreCase(cause.getMessage()))) {
                return Outcome.TIMEOUT;
            }

            if (cause instanceof OpenAIServiceException serviceException) {

                int status = serviceException.statusCode();

                // 외부 API 요청 한도 초과
                if (status == 429) {
                    return Outcome.RATE_LIMIT;
                }

                // 외부 서버 내부 오류 및 서비스 이용 불가
                if (status >= 500 && status < 600) {
                    return Outcome.SERVER_ERROR;
                }
            }

            // SDK 통신 오류 내부에 타임아웃이 있는지도 계속 검사한다.
            if (cause instanceof OpenAIIoException) {
                connectionError = true;
            }

            if (cause instanceof tools.jackson.core.JacksonException) {
                return Outcome.INVALID_RESPONSE;
            }

            cause = cause.getCause();
        }

        return connectionError
                ? Outcome.CONNECTION_ERROR
                : Outcome.OTHER_ERROR;
    }

    /**
     * 요청 결과와 처리 시간을 기록한다.
     * 점포 ID, 계정 ID, API 키, 프롬프트와 응답 원문은 제외한다.
     */
    private void recordOutcome(Outcome outcome, long startedAt) {

        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(
                nanoTime.getAsLong() - startedAt);

        if (outcome == Outcome.SUCCESS) {
            log.info("발주 추천 AI outcome={} elapsedMs={}",
                    outcome, elapsedMs);
        } else {
            log.warn("발주 추천 AI outcome={} elapsedMs={}",
                    outcome, elapsedMs);
        }
    }
}
