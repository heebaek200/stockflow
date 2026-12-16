package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

/**
 * 대시보드와 발주 추세에서 사용하는 공통 월 조회 범위다.
 * 한국 업무 월을 기준으로 입력 형식과 조회 순서를 검증한다.
 */
record MonthRange(YearMonth from, YearMonth to) {

    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    // 월 입력은 YYYY-MM 형식만 허용한다.
    private static final Pattern MONTH_FORMAT =
            Pattern.compile("[0-9]{4}-[0-9]{2}");

    // MySQL DATE 타입에서 지원하는 연도 범위
    private static final int MIN_YEAR = 1000;
    private static final int MAX_YEAR = 9999;

    /** 조회 기간을 검증하고 생략한 경우 최근 6개월을 반환한다. */
    static MonthRange of(String from, String to, Clock clock) {

        // 시작 월과 종료 월을 모두 생략하면 이번 달을 포함한다.
        if (from == null && to == null) {
            YearMonth current = YearMonth.now(clock.withZone(KOREA));
            return new MonthRange(current.minusMonths(5), current);
        }

        // 한쪽만 입력한 경우 누락된 필드를 안내한다.
        if (from == null || to == null) {
            throw new InvalidFieldException(
                    from == null ? "fromMonth" : "toMonth",
                    FieldErrorCode.REQUIRED,
                    "시작 월과 종료 월을 함께 지정해 주세요.");
        }

        YearMonth first = parse(from, "fromMonth");
        YearMonth last = parse(to, "toMonth");

        // 시작 월이 종료 월보다 늦으면 조회할 수 없다.
        if (first.isAfter(last)) {
            throw new InvalidFieldException(
                    "fromMonth",
                    FieldErrorCode.INVALID_VALUE,
                    "시작 월은 종료 월보다 늦을 수 없습니다.");
        }

        return new MonthRange(first, last);
    }

    /** 월 형식과 실제 달력의 월, DB에서 지원하는 연도를 검사한다. */
    private static YearMonth parse(String value, String field) {

        if (!MONTH_FORMAT.matcher(value).matches()) {
            throw invalidFormat(field);
        }

        try {
            // 00월, 13월 등 존재하지 않는 월을 거절한다.
            YearMonth month = YearMonth.parse(value);

            // Java에서 해석 가능하더라도 DB 지원 범위를 벗어나면 거절한다.
            if (month.getYear() < MIN_YEAR || month.getYear() > MAX_YEAR) {
                throw new InvalidFieldException(
                        field,
                        FieldErrorCode.OUT_OF_RANGE,
                        "1000년부터 9999년까지 입력해 주세요.");
            }

            return month;
        } catch (DateTimeParseException exception) {
            throw invalidFormat(field);
        }
    }

    /** 월 형식 오류에 동일한 필드 오류 코드와 안내 문구를 적용한다. */
    private static InvalidFieldException invalidFormat(String field) {
        return new InvalidFieldException(
                field,
                FieldErrorCode.INVALID_FORMAT,
                "YYYY-MM 형식의 유효한 월을 입력해 주세요.");
    }
}