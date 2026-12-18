package com.stockflow.stockflow.account.security.social;


import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.security.RefreshCookies;
import com.stockflow.stockflow.account.service.SocialAccounts;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import tools.jackson.databind.ObjectMapper;

/**
 * 외부 오류 원문을 노출하지 않고 계약된 결과와 기존 갱신 쿠키만 반환한다.
 * 최신 흐름 검사는 Redis 기준이며 브라우저의 응답 도착 순서는 제어하지 않는다.
 */
public final class SocialLoginHandlers {
    private final SocialAccounts accounts;
    private final SocialFlows flows;
    private final ObjectMapper json;
    public SocialLoginHandlers(SocialAccounts accounts, SocialFlows flows, ObjectMapper json) {
        this.accounts = accounts; this.flows = flows; this.json = json;
    }
    public void success(HttpServletRequest request, HttpServletResponse response, Authentication authentication) throws IOException {
        SocialFlows.Context context = (SocialFlows.Context) request.getAttribute(SocialAuthorizationRequests.CONTEXT);
        if (context == null || !flows.current(context, "callback")) { redirect(response, "failed"); return; }
        OAuth2AuthenticationToken token = (OAuth2AuthenticationToken) authentication;
        try {
            SocialProfile profile = "google".equals(token.getAuthorizedClientRegistrationId())
                    ? SocialProfile.google((OidcUser) token.getPrincipal()) : SocialProfile.naver(token.getPrincipal().getAttributes());
            LoginSessions.Login login = accounts.login(profile, context);
            if (login == null) {
                flows.pending(context, profile);
                if (!flows.current(context, "signup")) { redirect(response, "failed"); return; }
                response.addHeader(HttpHeaders.SET_COOKIE, SocialCookies.signup(context).toString());
                response.addHeader(HttpHeaders.SET_COOKIE, SocialCookies.expireStart().toString());
                redirect(response, "email_required");
            } else {
                if (!flows.current(context, "done")) { accounts.revoke(login); redirect(response, "failed"); return; }
                response.addHeader(HttpHeaders.SET_COOKIE, RefreshCookies.issue(login.refreshCookie()).toString());
                response.addHeader(HttpHeaders.SET_COOKIE, SocialCookies.expireStart().toString());
                redirect(response, "success");
            }
        } catch (BusinessException error) {
            if (error.code() != ErrorCode.UNAUTHENTICATED) throw error;
            failure(request, response, null);
        } catch (OAuth2AuthenticationException error) {
            failure(request, response, error);
        }
    }
    public void failure(HttpServletRequest request, HttpServletResponse response, AuthenticationException error) throws IOException {
        SocialFlows.Context context = (SocialFlows.Context) request.getAttribute(SocialAuthorizationRequests.CONTEXT);
        boolean consumed = context != null && flows.fail(context);
        if (consumed) response.addHeader(HttpHeaders.SET_COOKIE, SocialCookies.expireStart().toString());
        redirect(response, consumed && "access_denied".equals(request.getParameter("error")) ? "cancelled" : "failed");
    }
    public void internal(HttpServletResponse response, ErrorCode code) throws IOException {
        response.setStatus(code.status()); response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        json.writeValue(response.getOutputStream(), ApiResponse.failure(code, List.of()));
    }
    public static void redirect(HttpServletResponse response, String result) {
        response.setStatus(303); response.setHeader(HttpHeaders.LOCATION, "/login?social=" + result);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
    }
}
