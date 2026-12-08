package com.stockflow.stockflow.billing.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class EntitlementPeriodTest {

    private static final LocalDateTime ACQUIRED_AT = LocalDateTime.of(2026, 12, 7, 12, 0);

    @Test
    void 첫_결제는_획득한_시각부터_30일을_부여한다() {
        EntitlementPeriod period = EntitlementPeriod.grant(ACQUIRED_AT, null);

        assertThat(period.acquiredAt()).isEqualTo(ACQUIRED_AT);
        assertThat(period.startsAt()).isEqualTo(ACQUIRED_AT);
        assertThat(period.expiresAt()).isEqualTo(ACQUIRED_AT.plusDays(30));
    }

    @Test
    void 활성_이용권이_있으면_기존_만료_시각부터_30일을_연장한다() {
        LocalDateTime latestExpiresAt = ACQUIRED_AT.plusDays(12);

        EntitlementPeriod period = EntitlementPeriod.grant(ACQUIRED_AT, latestExpiresAt);

        assertThat(period.startsAt()).isEqualTo(latestExpiresAt);
        assertThat(period.expiresAt()).isEqualTo(latestExpiresAt.plusDays(30));
    }

    @Test
    void 기존_이용권이_이미_만료됐으면_새_획득_시각부터_시작한다() {
        EntitlementPeriod period = EntitlementPeriod.grant(ACQUIRED_AT, ACQUIRED_AT.minusNanos(1));

        assertThat(period.startsAt()).isEqualTo(ACQUIRED_AT);
        assertThat(period.expiresAt()).isEqualTo(ACQUIRED_AT.plusDays(30));
    }

    @Test
    void 기존_만료_시각이_획득_시각과_같으면_새_획득_시각부터_시작한다() {
        EntitlementPeriod period = EntitlementPeriod.grant(ACQUIRED_AT, ACQUIRED_AT);

        assertThat(period.startsAt()).isEqualTo(ACQUIRED_AT);
        assertThat(period.expiresAt()).isEqualTo(ACQUIRED_AT.plusDays(30));
    }

    @Test
    void 시작_시각이_획득_시각보다_앞서면_거절한다() {
        assertThatThrownBy(() -> new EntitlementPeriod(
                ACQUIRED_AT,
                ACQUIRED_AT.minusSeconds(1),
                ACQUIRED_AT.plusDays(30).minusSeconds(1)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
    }

    @Test
    void 부여_기간이_정확히_30일이_아니면_거절한다() {
        assertThatThrownBy(() -> new EntitlementPeriod(
                ACQUIRED_AT,
                ACQUIRED_AT,
                ACQUIRED_AT.plusDays(29)
        ))
                .isInstanceOf(BusinessException.class)
                .extracting(exception -> ((BusinessException) exception).code())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
    }
}
