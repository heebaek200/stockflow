package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.recommendation.entity.AreaUsageReference;
import com.stockflow.stockflow.recommendation.service.RecommendationDailyDemand.Average;
import com.stockflow.stockflow.recommendation.service.RecommendationDailyDemand.Pattern;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 매장 자체 소비 이력과 상권 참고량 중 추천에 사용할 근거를 선택한다.
 * 매장 이력이 충분하면 기존 매장 데이터를 우선 사용한다.
 */
@Component
@RequiredArgsConstructor
class RecommendationForecastSelector {

    private final RecommendationAreaLookup areaLookup;

    /**
     * 실입고 횟수와 관측 일수에 따라 추천 근거를 결정한다.
     * 월별 관측값은 월평균 설정을 사용하는 경우에만 계산한다.
     */
    Selection select(
            RecommendationInputs.Data data,
            String itemKey,
            Function<LocalDate, Pattern> classify,
            Supplier<Map<YearMonth, Average>> monthlyObservations) {

        // 별도 자료 ID를 지정하지 않은 기존 호출 방식을 유지한다.
        return select(data, itemKey, classify,
                monthlyObservations, Optional.empty());
    }

    /** 서버에서 지정한 상권 자료 ID까지 포함해 추천 근거를 선택한다. */
    Selection select(
            RecommendationInputs.Data data,
            String itemKey,
            Function<LocalDate, Pattern> classify,
            Supplier<Map<YearMonth, Average>> monthlyObservations,
            Optional<Long> referenceId) {

        // 실입고 10회 이상과 관측 7일 이상을 모두 충족해야
        // 해당 매장의 자체 소비 이력을 추천에 사용할 수 있다.
        if (data.hasStoreHistory()) {

            // 품목별 추천 설정에 저장된 평균 산정 방식을 적용한다.
            RecommendationForecast forecast =
                    switch (data.settings().forecastBasis()) {

                        // 날짜 유형·시즌·요일에 일치하는 소비 표본을 사용한다.
                        case DAILY_AVERAGE ->
                                RecommendationForecast.fromDailyHistory(
                                        data.consumption(),
                                        classify);

                        // 선정된 월별 관측값을 일 기준 평균 소모량으로 환산한다.
                        case MONTHLY_AVERAGE ->
                                RecommendationForecast.fromMonthlyHistory(
                                        monthlyObservations.get());
                    };

            return new Selected(forecast);
        }

        // 매장 이력이 부족하면 상권 비교 자료를 조회한다.
        // 지정한 자료 ID까지 DB 조회 조건에 포함해 불필요한 객체 생성을 줄인다.
        List<AreaUsageReference> candidates = areaLookup.findCandidates(
                data,
                itemKey,
                referenceId.orElse(null));

        // 매장 이력과 비교 가능한 상권 자료가 모두 부족한 경우다.
        // 판정에 사용한 기준과 실제 값을 함께 안내해 부족한 조건을 확인할 수 있도록 한다.
        if (candidates.isEmpty()) {
            return new Unavailable(
                    ("매장 소비 이력이 부족하고 비교 가능한 상권 참고량이 없습니다. "
                            + "매장 이력 적용 기준은 실입고 %d회 이상, 소비 관측일 %d일 이상입니다. "
                            + "현재 실입고 %d회, 소비량 참조 기간 %d일 중 소비 관측일 %d일입니다.")
                            .formatted(
                                    RecommendationOrderFormula.MIN_RECEIPT_COUNT,
                                    RecommendationOrderFormula.MIN_OBSERVED_DAYS,
                                    data.receiptCount(),
                                    data.settings().lookbackDays(),
                                    data.consumption().size()));
        }

        // 집계 기간이나 출처가 다른 후보가 여러 건이면
        // 임의로 첫 번째 자료를 선택하지 않고 별도 선정 단계로 전달한다.
        if (candidates.size() > 1) {
            return new MultipleReferences(List.copyOf(candidates));
        }

        // 비교 조건에 일치하는 유일한 상권 참고량을 사용한다.
        return new Selected(
                RecommendationForecast.fromAreaReference(
                        candidates.getFirst()));
    }

    /** 추천 근거 선택 이후 발생할 수 있는 결과를 제한한다. */
    sealed interface Selection
            permits Selected, Unavailable, MultipleReferences {}

    /** 매장 이력 또는 상권 참고량으로 예상 소모량을 계산할 수 있는 상태다. */
    record Selected(RecommendationForecast forecast)
            implements Selection {}

    /** 매장 이력과 상권 자료가 모두 부족한 상태다. */
    record Unavailable(String reason)
            implements Selection {}

    /** 비교 조건을 통과한 후보에서 지정한 자료를 선택한다. */
    record MultipleReferences(List<AreaUsageReference> candidates)
            implements Selection {

        RecommendationForecast resolve(long referenceId) {

            // 후보 목록을 한 번만 탐색하고 예측 객체로 변환한다.
            return candidates.stream()
                    .filter(candidate -> candidate.getId() == referenceId)
                    .findFirst()
                    .map(RecommendationForecast::fromAreaReference)
                    .orElseThrow(() -> new IllegalStateException(
                            "비교 대상에 없는 상권 참고량입니다."));
        }
    }
}