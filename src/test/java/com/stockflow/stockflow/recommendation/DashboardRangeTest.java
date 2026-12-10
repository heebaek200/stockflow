package com.stockflow.stockflow.recommendation;

import static org.assertj.core.api.Assertions.*;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.recommendation.service.DashboardService;
import java.time.*;
import org.junit.jupiter.api.Test;

class DashboardRangeTest {
    @Test
    void defaultsToSixKoreanMonthsAcrossUtcMonthBoundary() {
        Clock clock=Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"),ZoneOffset.UTC);
        DashboardService.MonthRange range=DashboardService.range(null,null,clock);
        assertThat(range.from()).isEqualTo(YearMonth.of(2026,7));
        assertThat(range.to()).isEqualTo(YearMonth.of(2026,12));
    }
    @Test
    void rejectsUnpairedMalformedAndReversedMonths() {
        Clock clock=Clock.systemUTC();
        assertThatThrownBy(()->DashboardService.range("2026-01",null,clock)).isInstanceOf(InvalidFieldException.class);
        assertThatThrownBy(()->DashboardService.range("2026-1","2026-02",clock)).isInstanceOf(InvalidFieldException.class);
        assertThatThrownBy(()->DashboardService.range("2026-13","2026-12",clock)).isInstanceOf(InvalidFieldException.class);
        assertThatThrownBy(()->DashboardService.range("2026-12","2026-11",clock)).isInstanceOf(InvalidFieldException.class);
    }
}
