package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.recommendation.dto.RecommendationResponse;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

/**
 * 한 번의 추천 실행에서 사용할 기준 시각과 예정 입고일을 관리한다.
 * 계산 도중 자정이나 월말을 지나더라도 동일한 업무일을 사용한다.
 */
record RecommendationRun(
        OffsetDateTime calculatedAt,
        LocalDate expectedReceiptOn
) {

    // DB 설계서에서 정의한 한국 업무 시간대다.
    private static final ZoneOffset BUSINESS_OFFSET =
            ZoneOffset.ofHours(9);

    /** 서버 시계를 한 번만 읽어 추천 실행 기준 시각을 생성한다. */
    static RecommendationRun start(
            Clock clock,
            LocalDate expectedReceiptOn) {

        // DB의 DATETIME(6) 정밀도에 맞게 마이크로초 단위까지 유지한다.
        OffsetDateTime calculatedAt = clock.instant()
                .atOffset(ZoneOffset.UTC)
                .truncatedTo(ChronoUnit.MICROS);

        return new RecommendationRun(
                calculatedAt,
                expectedReceiptOn);
    }

    /** UTC 추천 실행 시각을 한국 업무일로 변환한다. */
    LocalDate today() {
        return calculatedAt
                .withOffsetSameInstant(BUSINESS_OFFSET)
                .toLocalDate();
    }

    /** 한국 업무일을 기준으로 다음 달을 추천 대상 월로 결정한다. */
    YearMonth targetMonth() {
        // 12월에 실행하면 다음 연도 1월로 자동 전환된다.
        return YearMonth.from(today()).plusMonths(1);
    }

    /**
     * 추천 수량 산출에 성공한 경우 발주량과 계산 근거를 조립한다.
     * 실제 현재고에는 어떠한 변경도 수행하지 않는다.
     */
    RecommendationSnapshotWriter.Result calculate(
            RecommendationInputs.Data data,
            RecommendationForecast forecast,
            RecommendationCalendar calendar,
            RecommendationOrderPlan.Consumption consumption) {

        // 조회 당시의 실제 현재고와 품목별 설정으로 권장량을 확정한다.
        RecommendationOrderPlan.Result plan =
                RecommendationOrderPlan.calculate(
                        forecast,
                        data.settings(),
                        expectedReceiptOn,
                        data.balance().getQuantity(),
                        consumption);

        // 동일한 추천 기준일을 사용해 다음 달 수요와 계산 근거를 조립한다.
        return RecommendationResultFactory.create(
                data,
                forecast,
                plan,
                calendar,
                today());
    }

    /**
     * 매장 소비 이력과 비교 가능한 상권 자료가 모두 부족한 경우
     * 권장 수량과 계산 근거 없이 산출 불가 사유를 반환한다.
     */
    RecommendationResponse unavailable(
            RecommendationInputs.Data data,
            String reason) {

        // 산출 불가는 추천 스냅샷을 생성하지 않고 응답만 반환한다.
        return RecommendationResponse.unavailable(
                data.item().getId(),
                calculatedAt,
                expectedReceiptOn,
                targetMonth(),
                data.item().getBaseUnit(),
                reason);
    }
}