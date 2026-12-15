package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.recommendation.enums.ForecastBasis;
import com.stockflow.stockflow.recommendation.enums.SafetyStockBasis;
import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService.Settings;
import com.stockflow.stockflow.recommendation.service.RecommendationExecutionService.CalculationBasis;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 예상 소비 기간의 시작일과 안전재고 계산에 사용할 일평균을 검증한다. */
class RecommendationCalculationBasisTest {
    private static final Settings SETTINGS = new Settings((short) 28, (short) 3, (short) 2, null,
            ForecastBasis.DAILY_AVERAGE, SafetyStockBasis.DAILY_CONSUMPTION_PERCENT,
            new BigDecimal("0.40"), 1, 1);

    @Test
    void bothPeriodsStartTodayButAverageUsesOnlyCoverageDaysAcrossYearEnd() {
        LocalDate today = LocalDate.of(2026, 12, 28);
        LocalDate arrival = today.plusDays(3);
        List<LocalDate> visited = new ArrayList<>();
        CalculationBasis basis = RecommendationCalculationBasis.create(today, arrival, SETTINGS, date -> {
            visited.add(date);
            return Value.of(date.equals(arrival) ? 8 : 7);
        });
        assertThat(basis.beforeReceiptStart()).isEqualTo(today);
        assertThat(basis.leadTimeStart()).isEqualTo(today);
        assertThat(visited).containsExactly(arrival, arrival.plusDays(1), arrival.plusDays(2));
        // 22/3은 순환소수다. 중간 반올림했다면 3을 곱해도 22가 되지 않는다.
        Value average = basis.dailyAverage();
        assertThat(average.numerator().multiply(BigDecimal.valueOf(3)))
                .isEqualByComparingTo(average.denominator().multiply(BigDecimal.valueOf(22)));
    }

    @Test
    void sameDayArrivalHasNoPreReceiptDaysAndIncludesLeapDay() {
        LocalDate today = LocalDate.of(2028, 2, 29);
        CalculationBasis basis = RecommendationCalculationBasis.create(today, today, SETTINGS,
                date -> Value.of(date.equals(today) ? 9 : 0));
        assertThat(basis.beforeReceiptStart()).isEqualTo(today);
        assertThat(basis.dailyAverage().display()).isEqualByComparingTo("3");
    }
}
