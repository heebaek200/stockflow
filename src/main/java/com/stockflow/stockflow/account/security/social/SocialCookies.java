package com.stockflow.stockflow.account.security.social;


import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import org.springframework.http.ResponseCookie;

/** 외부 콜백용 Lax 쿠키와 가입 제출용 Strict 쿠키의 공통 경로를 유지한다. */
public final class SocialCookies {
    public static final String START = "stockflow_oauth_state";
    public static final String SIGNUP = "stockflow_social_signup";
    private SocialCookies() {}
    public static ResponseCookie start(String browser) { return cookie(START, browser, "Lax", 600); }
    public static ResponseCookie signup(SocialFlows.Context context) { return cookie(SIGNUP, context.signupCookie(), "Strict", 1200); }
    public static ResponseCookie expireStart() { return cookie(START, "", "Lax", 0); }
    public static ResponseCookie expireSignup() { return cookie(SIGNUP, "", "Strict", 0); }
    private static ResponseCookie cookie(String name, String value, String sameSite, long seconds) {
        return ResponseCookie.from(name, value).httpOnly(true).secure(true).sameSite(sameSite)
                .path("/api/auth/social").maxAge(Duration.ofSeconds(seconds)).build();
    }
    public static String read(HttpServletRequest request, String name) {
        String value = null;
        if (request.getCookies() != null) for (Cookie cookie : request.getCookies()) if (name.equals(cookie.getName())) {
            if (value != null) return null;
            value = cookie.getValue();
        }
        return value;
    }
    public static String browser(HttpServletRequest request) {
        String browser = read(request, START);
        if (SocialFlows.validBrowser(browser)) return browser;
        String signup = read(request, SIGNUP);
        if (signup != null) {
            String[] parts = signup.split("\\.", -1);
            if (parts.length == 2 && SocialFlows.validBrowser(parts[0]) && SocialFlows.validFlow(parts[1])) return parts[0];
        }
        return SocialFlows.newBrowser();
    }
}
