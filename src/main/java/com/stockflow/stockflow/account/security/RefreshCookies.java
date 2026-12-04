package com.stockflow.stockflow.account.security;

import java.time.Duration;
import org.springframework.http.ResponseCookie;

/** 직접·소셜 로그인과 로그아웃이 같은 갱신 쿠키 계약을 사용한다. */
public final class RefreshCookies {
    public static final String NAME = "stockflow_refresh";
    private RefreshCookies() {}
    public static ResponseCookie issue(String value) { return cookie(value, Duration.ofDays(7)); }
    public static ResponseCookie expire() { return cookie("", Duration.ZERO); }
    private static ResponseCookie cookie(String value, Duration age) {
        return ResponseCookie.from(NAME, value).httpOnly(true).secure(true).path("/api/auth")
                .sameSite("Strict").maxAge(age).build();
    }
}
