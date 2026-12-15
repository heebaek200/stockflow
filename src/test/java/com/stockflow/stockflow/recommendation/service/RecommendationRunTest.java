package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 한국 자정 경계와 DB 저장 정밀도를 같은 실행 시각으로 검증한다. */
class RecommendationRunTest {
    @ParameterizedTest
    @CsvSource({
            "2026-12-31T14:59:59.999999999Z, 2026-12-31, 2027-01",
            "2026-12-31T15:00:00Z, 2027-01-01, 2027-02",
            "2028-02-28T15:00:00Z, 2028-02-29, 2028-03",
            "2028-02-29T15:00:00Z, 2028-03-01, 2028-04"
    })
    void usesKoreanBusinessDateEvenWhenServerZoneDiffers(Instant instant, LocalDate day, YearMonth target) {
        Clock clock = Clock.fixed(instant, ZoneOffset.ofHours(-5));
        RecommendationRun run = RecommendationRun.start(clock, day.plusMonths(2));
        assertThat(run.today()).isEqualTo(day);
        assertThat(run.targetMonth()).isEqualTo(target);
        assertThat(run.calculatedAt().getOffset()).isEqualTo(ZoneOffset.UTC);
        assertThat(run.expectedReceiptOn()).isEqualTo(day.plusMonths(2));
    }

    @Test
    void readsClockOnceAndTruncatesInsteadOfRoundingAcrossMidnight() {
        Clock clock = mock(Clock.class);
        when(clock.instant()).thenReturn(Instant.parse("2026-12-31T14:59:59.999999999Z"),
                Instant.parse("2026-12-31T15:00:00Z"));
        RecommendationRun run = RecommendationRun.start(clock, LocalDate.of(2027, 1, 2));
        assertThat(run.today()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(run.targetMonth()).isEqualTo(YearMonth.of(2027, 1));
        assertThat(run.calculatedAt().toInstant()).isEqualTo(Instant.parse("2026-12-31T14:59:59.999999Z"));
        verify(clock).instant();
    }
}
