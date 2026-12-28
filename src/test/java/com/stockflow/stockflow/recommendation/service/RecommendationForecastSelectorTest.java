package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow.recommendation.entity.AreaUsageReference;
import com.stockflow.stockflow.recommendation.enums.ForecastBasis;
import com.stockflow.stockflow.recommendation.enums.RecommendationSource;
import com.stockflow.stockflow.recommendation.enums.SafetyStockBasis;
import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService.Settings;
import com.stockflow.stockflow.recommendation.service.RecommendationDailyDemand.Average;
import com.stockflow.stockflow.recommendation.service.RecommendationForecastSelector.MultipleReferences;
import com.stockflow.stockflow.recommendation.service.RecommendationForecastSelector.Selected;
import com.stockflow.stockflow.recommendation.service.RecommendationForecastSelector.Selection;
import com.stockflow.stockflow.recommendation.service.RecommendationForecastSelector.Unavailable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 매장 표본 경계에서 실제로 선택한 추천 출처와 계산 방식을 확인한다. */
class RecommendationForecastSelectorTest {
    private static final String KEY = "BEAN_ESPRESSO";
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 14);
    private final RecommendationAreaLookup lookup = mock(RecommendationAreaLookup.class);
    private final RecommendationForecastSelector selector = new RecommendationForecastSelector(lookup);

    @Test
    void confirmedZerosAreStoreHistoryAtBothThresholds() {
        RecommendationInputs.Data data = inputs(10, 7, ForecastBasis.DAILY_AVERAGE);
        RecommendationCalendar calendar = new RecommendationCalendar(Set.of(), List.of());
        Selection selection = selector.select(data, KEY, day -> calendar.pattern(day).orElseThrow(),
                () -> { throw new AssertionError("일평균 선택 시 월별 집계를 실행했습니다."); });
        RecommendationForecast forecast = assertInstanceOf(Selected.class, selection).forecast();
        assertThat(forecast.source()).isEqualTo(RecommendationSource.STORE_HISTORY);
        assertThat(forecast.dailyDemand(TODAY).isZero()).isTrue();
        verifyNoInteractions(lookup);
    }

    @Test
    void usesObservedDaysAndLeapMonthLengthsBeforeOrdering() {
        NavigableMap<LocalDate, BigDecimal> samples = new TreeMap<>();
        // 2월 3일간 합계 45, 3월 4일간 합계 24. 달력 일수로 가중한 일평균은 10.35다.
        samples.put(LocalDate.of(2024, 2, 27), BigDecimal.valueOf(20));
        samples.put(LocalDate.of(2024, 2, 28), BigDecimal.valueOf(25));
        samples.put(LocalDate.of(2024, 2, 29), BigDecimal.ZERO);
        for (int day = 1; day <= 4; day++) {
            samples.put(LocalDate.of(2024, 3, day), BigDecimal.valueOf(6));
        }
        Settings settings = new Settings((short) 28, (short) 4, null, null, ForecastBasis.MONTHLY_AVERAGE,
                SafetyStockBasis.DAILY_CONSUMPTION_PERCENT, BigDecimal.ZERO, 1, 12);
        RecommendationInputs.Data data = new RecommendationInputs.Data(null, null, settings, 10, samples, List.of());
        Selection selection = selector.select(data, KEY,
                date -> { throw new AssertionError("월평균에 일별 패턴이 사용됐습니다."); },
                () -> RecommendationDailyDemand.groupByMonth(data.consumption()));
        RecommendationForecast forecast = assertInstanceOf(Selected.class, selection).forecast();
        LocalDate arrival = LocalDate.of(2024, 3, 5);
        RecommendationOrderPlan.Consumption input = RecommendationOrderPlan.Consumption.from(
                forecast, settings, 0, arrival, arrival, null, forecast.coverageDemand(arrival, settings.coverageDays()));
        RecommendationOrderPlan.Result plan = RecommendationOrderPlan.calculate(forecast, settings, 0, input);

        assertThat(plan.coverageConsumption().numerator()).isEqualByComparingTo(
                plan.coverageConsumption().denominator().multiply(new BigDecimal("41.4")));
        assertThat(plan.recommendedQuantity()).isEqualTo(48);
        verifyNoInteractions(lookup);
    }

    @Test
    void monthlyBasisUsesSuppliedMonthlySamplesWithoutDayClassification() {
        RecommendationInputs.Data data = inputs(10, 7, ForecastBasis.MONTHLY_AVERAGE);
        data.consumption().put(TODAY.minusDays(1), BigDecimal.valueOf(35));
        Selection selection = selector.select(data, KEY,
                day -> { throw new AssertionError("월평균 선택 시 일별 패턴을 조회했습니다."); },
                () -> Map.of(YearMonth.from(TODAY), new Average(BigDecimal.valueOf(35), 7)));
        RecommendationForecast forecast = assertInstanceOf(Selected.class, selection).forecast();
        assertThat(forecast.source()).isEqualTo(RecommendationSource.STORE_HISTORY);
        assertThat(forecast.coverageDemand(TODAY, 3).display()).isEqualByComparingTo("15");
        verifyNoInteractions(lookup);
    }

    @ParameterizedTest
    @CsvSource({"9,7", "10,6", "0,0"})
    void usesOnlyMatchingAreaReferenceWhenEitherThresholdIsMissed(long receipts, int days) {
        RecommendationInputs.Data data = inputs(receipts, days, ForecastBasis.MONTHLY_AVERAGE);
        AreaUsageReference row = mock(AreaUsageReference.class);
        when(row.getAverageDailyUsage()).thenReturn(new BigDecimal("3304.8000"));
        when(row.getSourceKey()).thenReturn("TEST_SOURCE");
        when(lookup.findCandidates(data, KEY, null)).thenReturn(List.of(row));
        RecommendationForecast forecast = assertInstanceOf(Selected.class, selectWithoutHistory(data)).forecast();
        assertThat(forecast.source()).isEqualTo(RecommendationSource.AREA_REFERENCE);
        assertThat(forecast.sourceKey()).isEqualTo("TEST_SOURCE");
        assertThat(forecast.dailyDemand(TODAY).display()).isEqualByComparingTo("3304.8");
    }

    /** 기준값과 요청별 실적을 구분하고, 참조 기간이 달라도 실제 관측일을 안내하는지 확인한다. */
    @ParameterizedTest
    @CsvSource({"9,7,8", "10,6,7", "0,0,28"})
    void missingEvidenceExplainsThresholdsAndActualHistory(long receipts, int days, short lookbackDays) {
        RecommendationInputs.Data data = inputs(receipts, days, ForecastBasis.DAILY_AVERAGE, lookbackDays);
        when(lookup.findCandidates(data, KEY, null)).thenReturn(List.of());
        Unavailable result = assertInstanceOf(Unavailable.class, selectWithoutHistory(data));
        assertThat(result.reason()).contains(
                "비교 가능한 상권 참고량이 없습니다",
                "실입고 10회 이상", "소비 관측일 7일 이상",
                "현재 실입고 " + receipts + "회",
                "소비량 참조 기간 " + lookbackDays + "일 중 소비 관측일 " + days + "일");
    }

    @Test
    void preservesCompetingReferencesForExplicitSelection() {
        RecommendationInputs.Data data = inputs(0, 0, ForecastBasis.DAILY_AVERAGE);
        AreaUsageReference first = mock(AreaUsageReference.class);
        AreaUsageReference second = mock(AreaUsageReference.class);
        when(lookup.findCandidates(data, KEY, null)).thenReturn(List.of(first, second));
        MultipleReferences result = assertInstanceOf(MultipleReferences.class, selectWithoutHistory(data));
        assertThat(result.candidates()).containsExactlyInAnyOrder(first, second);
    }

    private Selection selectWithoutHistory(RecommendationInputs.Data data) {
        return selector.select(data, KEY,
                day -> { throw new AssertionError("표본 부족 상태에서 일별 수요를 계산했습니다."); },
                () -> { throw new AssertionError("표본 부족 상태에서 월별 수요를 계산했습니다."); });
    }

    private static RecommendationInputs.Data inputs(long receipts, int days, ForecastBasis basis) {
        return inputs(receipts, days, basis, (short) 28);
    }

    private static RecommendationInputs.Data inputs(long receipts, int days, ForecastBasis basis, short lookbackDays) {
        Settings settings = new Settings(lookbackDays, (short) 3, null, null, basis,
                SafetyStockBasis.DAILY_CONSUMPTION_PERCENT, new BigDecimal("0.40"), 1, 1);
        NavigableMap<LocalDate, BigDecimal> samples = new TreeMap<>();
        for (int day = 1; day <= days; day++) {
            samples.put(TODAY.minusDays(day), BigDecimal.ZERO);
        }
        return new RecommendationInputs.Data(null, null, settings, receipts, samples, List.of());
    }
}
