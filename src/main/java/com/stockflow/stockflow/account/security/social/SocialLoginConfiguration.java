package com.stockflow.stockflow.account.security.social;


import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow._core.config.SocialClientSettings;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.service.SocialAccounts;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.LinkedHashMap;
import org.springframework.util.MultiValueMap;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.util.LinkedMultiValueMap;
import tools.jackson.databind.ObjectMapper;

/** 표준 OAuth2 Client를 기존 무상태 JWT 필터 체인에 연결한다. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SocialClientSettings.class)
public class SocialLoginConfiguration {
    @Bean
    ClientRegistrationRepository socialClients(SocialClientSettings settings, AuthSettings auth) {
        Map<String, ClientRegistration> values = new LinkedHashMap<>();
        if (settings.google() != null && settings.google().configured()) {
            SocialClientSettings.Client client = settings.google();
            ClientRegistration.Builder builder = CommonOAuth2Provider.GOOGLE.getBuilder("google").clientId(client.clientId()).clientSecret(client.clientSecret())
                    .scope("openid", "email", "profile").redirectUri(auth.origin() + "/api/auth/social/google/callback");
            if (client.authorizationUri() != null) builder.authorizationUri(client.authorizationUri());
            if (client.tokenUri() != null) builder.tokenUri(client.tokenUri());
            if (client.userInfoUri() != null) builder.userInfoUri(client.userInfoUri());
            if (client.issuerUri() != null) builder.issuerUri(client.issuerUri());
            if (client.jwkSetUri() != null) builder.jwkSetUri(client.jwkSetUri());
            values.put("google", builder.build());
        }
        if (settings.naver() != null && settings.naver().configured()) {
            SocialClientSettings.Client client = settings.naver();
            values.put("naver", ClientRegistration.withRegistrationId("naver").clientId(client.clientId()).clientSecret(client.clientSecret())
                    .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST).authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .authorizationUri(or(client.authorizationUri(), "https://nid.naver.com/oauth2.0/authorize"))
                    .tokenUri(or(client.tokenUri(), "https://nid.naver.com/oauth2.0/token"))
                    .userInfoUri(or(client.userInfoUri(), "https://openapi.naver.com/v1/nid/me")).userNameAttributeName("id")
                    .redirectUri(auth.origin() + "/api/auth/social/naver/callback").clientName("Naver").build());
        }
        return values::get;
    }

    @Bean
    SocialSecurity socialSecurity(ClientRegistrationRepository clients, SocialFlows flows, SocialAccounts accounts, ObjectMapper json) {
        return new SocialSecurity(clients, flows, accounts, json);
    }

    private static String or(String value, String fallback) { return value == null ? fallback : value; }

    public static final class SocialSecurity {
        private final ClientRegistrationRepository clients;
        private final SocialAuthorizationRequests requests;
        private final SocialLoginHandlers handlers;
        private final SocialSafetyFilter safety;

        SocialSecurity(ClientRegistrationRepository clients, SocialFlows flows, SocialAccounts accounts, ObjectMapper json) {
            this.clients = clients; requests = new SocialAuthorizationRequests(clients, flows);
            handlers = new SocialLoginHandlers(accounts, flows, json); safety = new SocialSafetyFilter(clients, flows, handlers);
        }

        public void configure(HttpSecurity http) throws Exception {
            RestClientAuthorizationCodeTokenResponseClient tokenClient = new RestClientAuthorizationCodeTokenResponseClient();
            tokenClient.addParametersConverter(grant -> {
                MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
                if ("naver".equals(grant.getClientRegistration().getRegistrationId())) {
                    params.set("state", grant.getAuthorizationExchange().getAuthorizationRequest().getState());
                }
                return params;
            });
            DefaultOAuth2UserService naver = new DefaultOAuth2UserService();
            naver.setAttributesConverter(request -> attributes -> {
                SocialProfile profile = SocialProfile.naver(attributes);
                Map<String, Object> flat = new LinkedHashMap<>(attributes); flat.put("id", profile.subject());
                return flat;
            });
            http.securityContext(config -> config.securityContextRepository(new NullSecurityContextRepository()))
                    .requestCache(config -> config.requestCache(new NullRequestCache()))
                    .oauth2Login(config -> config.clientRegistrationRepository(clients).authorizedClientRepository(new DiscardAuthorizedClients())
                            .loginPage("/login").authorizationEndpoint(endpoint -> endpoint.authorizationRequestResolver(requests).authorizationRequestRepository(requests))
                            .redirectionEndpoint(endpoint -> endpoint.baseUri("/api/auth/social/*/callback"))
                            .tokenEndpoint(endpoint -> endpoint.accessTokenResponseClient(tokenClient))
                            .userInfoEndpoint(endpoint -> endpoint.userService(naver).oidcUserService(new OidcUserService()))
                            .successHandler(handlers::success).failureHandler(handlers::failure)
                            .withObjectPostProcessor(new ObjectPostProcessor<OAuth2AuthorizationRequestRedirectFilter>() {
                                @Override public <O extends OAuth2AuthorizationRequestRedirectFilter> O postProcess(O filter) {
                                    filter.setAuthenticationFailureHandler((request, response, error) -> handlers.internal(response, ErrorCode.INTERNAL_ERROR));
                                    return filter;
                                }
                            }))
                    .addFilterBefore(safety, OAuth2AuthorizationRequestRedirectFilter.class);
        }
    }

    /** 외부 제공자 토큰을 서버 세션이나 장기 저장소에 저장하지 않는다. */
    private static final class DiscardAuthorizedClients implements OAuth2AuthorizedClientRepository {
        @Override public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(String id, Authentication principal, HttpServletRequest request) { return null; }
        @Override public void saveAuthorizedClient(OAuth2AuthorizedClient client, Authentication principal, HttpServletRequest request, HttpServletResponse response) {}
        @Override public void removeAuthorizedClient(String id, Authentication principal, HttpServletRequest request, HttpServletResponse response) {}
    }
}
