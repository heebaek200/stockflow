package com.stockflow.stockflow.account.security.social;

import com.stockflow.stockflow._core.error.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.web.filter.OncePerRequestFilter;

/** 계약에 없는 콜백 조합을 차단하고 필터 계층의 내부 오류를 민감 정보 없이 반환한다. */
public final class SocialSafetyFilter extends OncePerRequestFilter {
    private final ClientRegistrationRepository clients;
    private final SocialFlows flows;
    private final SocialLoginHandlers handlers;
    public SocialSafetyFilter(ClientRegistrationRepository clients, SocialFlows flows, SocialLoginHandlers handlers) {
        this.clients = clients; this.flows = flows; this.handlers = handlers;
    }
    @Override protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().substring(request.getContextPath().length()).startsWith("/api/auth/social/");
    }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            String start = SocialAuthorizationRequests.provider(request, "start");
            String callback = SocialAuthorizationRequests.provider(request, "callback");
            String provider = start == null ? callback : start;
            if (provider != null && !"GET".equals(request.getMethod())) {
                response.setHeader(HttpHeaders.ALLOW, "GET");
                handlers.internal(response, ErrorCode.METHOD_NOT_ALLOWED);
                return;
            }
            if (provider != null) {
                if (!Set.of("google", "naver").contains(provider)) { handlers.internal(response, ErrorCode.RESOURCE_NOT_FOUND); return; }
                if (clients.findByRegistrationId(provider) == null) { handlers.internal(response, ErrorCode.INTERNAL_ERROR); return; }
                if (callback != null && !validCallback(request)) {
                    String browser = SocialCookies.read(request, SocialCookies.START), state = request.getParameter("state");
                    if (single(request, "state") && SocialFlows.validBrowser(browser) && SocialFlows.validFlow(state)
                            && flows.fail(new SocialFlows.Context(browser, state, provider))) {
                        response.addHeader(HttpHeaders.SET_COOKIE, SocialCookies.expireStart().toString());
                    }
                    SocialLoginHandlers.redirect(response, "failed"); return;
                }
            }
            chain.doFilter(request, response);
        } catch (OAuth2AuthenticationException error) {
            handlers.failure(request, response, error);
        } catch (RuntimeException error) {
            LoggerFactory.getLogger(SocialSafetyFilter.class).error("Social authentication unavailable type={}", error.getClass().getSimpleName());
            if (!response.isCommitted()) { response.resetBuffer(); handlers.internal(response, ErrorCode.INTERNAL_ERROR); }
        }
    }
    private static boolean validCallback(HttpServletRequest request) {
        if (!single(request, "state") || !SocialFlows.validFlow(request.getParameter("state"))) return false;
        boolean code = single(request, "code"), error = single(request, "error");
        if (request.getParameterMap().containsKey("code") && request.getParameterMap().containsKey("error")) return false;
        if (code == error) return false;
        return !request.getParameterMap().containsKey("error_description") || single(request, "error_description");
    }
    private static boolean single(HttpServletRequest request, String name) {
        String[] values = request.getParameterValues(name);
        return values != null && values.length == 1 && values[0] != null && !values[0].isBlank() && values[0].length() <= 4096;
    }
}
