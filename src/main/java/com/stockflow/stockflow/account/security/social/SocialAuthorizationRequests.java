package com.stockflow.stockflow.account.security.social;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

/** 표준 요청 생성기를 사용하되 요청 보존과 일회성 소모는 공유 Redis에서 수행한다. */
public final class SocialAuthorizationRequests implements OAuth2AuthorizationRequestResolver,
        AuthorizationRequestRepository<OAuth2AuthorizationRequest> {
    public static final String CONTEXT = SocialAuthorizationRequests.class.getName() + ".context";
    private final DefaultOAuth2AuthorizationRequestResolver resolver;
    private final SocialFlows flows;
    public SocialAuthorizationRequests(ClientRegistrationRepository clients, SocialFlows flows) {
        this.resolver = new DefaultOAuth2AuthorizationRequestResolver(clients, "/api/auth/social");
        this.flows = flows;
    }
    public static String provider(HttpServletRequest request, String ending) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String prefix = "/api/auth/social/", suffix = "/" + ending;
        if (!path.startsWith(prefix) || !path.endsWith(suffix)) return null;
        String provider = path.substring(prefix.length(), path.length() - suffix.length());
        return provider.contains("/") || provider.isEmpty() ? null : provider;
    }
    @Override public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
        String provider = provider(request, "start");
        return "GET".equals(request.getMethod()) && provider != null ? resolve(request, provider) : null;
    }
    @Override public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String registrationId) {
        return resolver.resolve(request, registrationId);
    }
    @Override public void saveAuthorizationRequest(OAuth2AuthorizationRequest value, HttpServletRequest request, HttpServletResponse response) {
        if (value == null) return;
        String browser = SocialCookies.browser(request);
        flows.start(browser, value.getAttribute("registration_id"), value);
        response.addHeader(HttpHeaders.SET_COOKIE, SocialCookies.start(browser).toString());
        if (SocialCookies.read(request, SocialCookies.SIGNUP) != null) response.addHeader(HttpHeaders.SET_COOKIE, SocialCookies.expireSignup().toString());
    }
    @Override public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        SocialFlows.Taken value = flows.load(SocialCookies.read(request, SocialCookies.START), provider(request, "callback"), request.getParameter("state"));
        return value == null ? null : value.request();
    }
    @Override public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request, HttpServletResponse response) {
        SocialFlows.Taken value = flows.take(SocialCookies.read(request, SocialCookies.START), provider(request, "callback"), request.getParameter("state"));
        if (value == null) return null;
        request.setAttribute(CONTEXT, value.context());
        return value.request();
    }
}
