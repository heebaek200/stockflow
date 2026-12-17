package com.stockflow.stockflow.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository;
import com.stockflow.stockflow.recommendation.dto.DashboardResponse;
import com.stockflow.stockflow.recommendation.service.DashboardService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class DashboardRangeTest {
    private final AccountPrincipal owner = new AccountPrincipal(1L, AccountRole.OWNER, "test");
    private final StockMovementRepository movements = mock(StockMovementRepository.class);
    private final DashboardService dashboard = new DashboardService(mock(StoreAuthorization.class), movements,
            Clock.fixed(Instant.parse("2026-11-30T15:00:00Z"), ZoneOffset.UTC));

    /** 한국 시간으로 월이 바뀐 직후에도 이번 달을 포함한 6개월을 조회한다. */
    @Test
    void defaultsToSixKoreanMonthsAcrossUtcMonthBoundary() {
        DashboardResponse result = dashboard.get(owner, 1L, null, null);
        assertThat(result.months()).extracting(DashboardResponse.Month::month)
                .containsExactly("2026-07", "2026-08", "2026-09", "2026-10", "2026-11", "2026-12");
        verify(movements).aggregateMonthlySales(1L, LocalDate.of(2026, 7, 1), LocalDate.of(2027, 1, 1));
    }

    /** 발주 추세 전용 12개월 제한이 대시보드에 적용되지 않아야 한다. */
    @Test
    void keepsThirteenMonthDashboardRange() {
        DashboardResponse result = dashboard.get(owner, 1L, "2025-12", "2026-12");
        assertThat(result.months()).hasSize(13);
        verify(movements).aggregateMonthlySales(1L, LocalDate.of(2025, 12, 1), LocalDate.of(2027, 1, 1));
    }

    /** 한쪽 월 누락, 잘못된 형식과 역전된 기간을 기존과 동일하게 거절한다. */
    @Test
    void rejectsUnpairedMalformedAndReversedMonths() {
        assertThatThrownBy(() -> dashboard.get(owner, 1L, "2026-01", null)).isInstanceOf(InvalidFieldException.class);
        assertThatThrownBy(() -> dashboard.get(owner, 1L, "2026-1", "2026-02")).isInstanceOf(InvalidFieldException.class);
        assertThatThrownBy(() -> dashboard.get(owner, 1L, "2026-13", "2026-12")).isInstanceOf(InvalidFieldException.class);
        assertThatThrownBy(() -> dashboard.get(owner, 1L, "2026-12", "2026-11")).isInstanceOf(InvalidFieldException.class);
    }
}
