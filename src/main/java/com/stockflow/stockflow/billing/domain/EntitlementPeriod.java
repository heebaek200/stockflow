package com.stockflow.stockflow.billing.domain;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;

import java.time.LocalDateTime;
import java.util.Objects;

// 결제 한 건으로 부여할 이용권의 적용 기간을 계산
public record EntitlementPeriod (LocalDateTime acquiredAt,  // 점주가 이용권 얻은 시각 (결제 성공한 때)
                                 LocalDateTime startsAt,  // 이용권 사용하기 시작하는 시각 (결제 직후 시작 or 기존 이용권 있으면 끝난 뒤)
                                 LocalDateTime expiresAt) {  // 이용권 사용할 수 있는 마지막 시각 (이 시각부터 만료된 상태)

    private static final long VALID_DAYS = 30;

    public EntitlementPeriod {
        Objects.requireNonNull(acquiredAt, "acquiredAt");
        Objects.requireNonNull(startsAt, "startsAt");
        Objects.requireNonNull(expiresAt, "expiresAt");

        // 시작 시각, 만료 시각 순서 확인
        if (!startsAt.isBefore(expiresAt)) {
            throw new BusinessException(ErrorCode.CONFLICT);
        }
    }

    // 유효한 이용권이 있으면 그 만료 시점부터, 없으면 지금부터 30일을 부여한다.
    public static EntitlementPeriod grant(
                                        LocalDateTime acquiredAt,  // 이번 결제가 성공한 시각
                                        LocalDateTime latestActiveExpiresAt) {  // 기존에 유효한 이용권 중 가장 늦은 만료 시각

        Objects.requireNonNull(acquiredAt, "acquiredAt");

        // 새 이용권 시작 시각
        LocalDateTime startsAt =
                latestActiveExpiresAt != null && latestActiveExpiresAt.isAfter(acquiredAt)
                    ? latestActiveExpiresAt
                    : acquiredAt;

        return new EntitlementPeriod(
                acquiredAt,
                startsAt,
                startsAt.plusDays(VALID_DAYS)
        );

    }
}
