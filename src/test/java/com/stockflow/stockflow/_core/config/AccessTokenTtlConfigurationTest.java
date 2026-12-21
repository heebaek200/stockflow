package com.stockflow.stockflow._core.config;


import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.stockflow.stockflow.account.controller.AuthApiController;
import com.stockflow.stockflow.account.dto.TokenResponse;
import com.stockflow.stockflow.account.security.AccessTokens;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.account.service.AccountService;
import com.stockflow.stockflow.account.service.EmailVerification;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.core.env.ConfigurableEnvironment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.SimpleCommandLinePropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

class AccessTokenTtlConfigurationTest {
    private static final String ORIGIN = "https://stockflow.example.test";
    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private static final AccountPrincipal PRINCIPAL =
            new AccountPrincipal(19, AccountRole.OWNER, UUID.randomUUID().toString());
    private static final String TTL_PROPERTY = "stockflow.auth.access-token-ttl";

    @Test
    void localLoginAndRefreshUseTwelveHoursByDefault() {
        context("local", null).run(result -> assertLoginAndRefresh(
                result.getBean(AccessTokens.class), result.getBean(AuthSettings.class), 43_200));
    }

    @Test
    void localLoginAndRefreshUseTheTenSecondEnvironmentOverride() {
        context("local", "10s").run(result -> assertLoginAndRefresh(
                result.getBean(AccessTokens.class), result.getBean(AuthSettings.class), 10));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "dev", "ci", "demo", "prod", "prod,local", "local,dev", "local,ci", "local,demo"})
    void environmentsOtherThanStandaloneLocalKeepFifteenMinutes(String profiles) {
        context(profiles, "12h").run(result ->
                assertLifetime(result.getBean(AccessTokens.class).issue(PRINCIPAL), 900));
        context(profiles, "12h").withInitializer(application -> application.getEnvironment().getPropertySources()
                .addFirst(new SimpleCommandLinePropertySource("--" + TTL_PROPERTY + "=24h")))
                .run(result -> assertLifetime(result.getBean(AccessTokens.class).issue(PRINCIPAL), 900));
    }

    @Test
    void defaultLocalProfileCannotEnableOverridesWithoutAnExplicitActiveProfile() {
        context("", "12h").withPropertyValues("spring.profiles.default=local", TTL_PROPERTY + "=24h")
                .run(result -> assertLifetime(result.getBean(AccessTokens.class).issue(PRINCIPAL), 900));
    }

    @Test
    void aMalformedLocalEnvironmentVariableIsIgnoredByProduction() {
        context("prod", "invalid").run(result ->
                assertLifetime(result.getBean(AccessTokens.class).issue(PRINCIPAL), 900));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0s", "-1s", "999ms", "1500ms", "PT1.5S", "1.5s", "invalid"})
    void invalidLocalDurationsFailAtStartup(String ttl) {
        context("local", ttl).run(result -> assertThat(result.getStartupFailure())
                .hasStackTraceContaining(TTL_PROPERTY));
    }

    @Test
    void aDurationOutsideTheJwtTimestampRangeFailsAtStartup() {
        context("local", "PT9223372036854775807S").run(result -> assertThat(result.getStartupFailure())
                .hasStackTraceContaining("JWT_ACCESS_TOKEN_TTL is too large for a JWT expiration timestamp"));
    }

    private static ApplicationContextRunner context(String profiles, String ttl) {
        return new ApplicationContextRunner().withInitializer(application -> {
            Map<String, Object> variables = new HashMap<>(Map.of(
                    "APP_ORIGIN", ORIGIN, "JWT_SIGNING_KEY_BASE64", KEY, "EMAIL_VERIFICATION_KEY_BASE64", KEY));
            if (ttl != null) {
                variables.put("JWT_ACCESS_TOKEN_TTL", ttl);
            }
            ConfigurableEnvironment environment = application.getEnvironment();
            environment.getPropertySources().replace(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                    new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, variables));
            environment.setActiveProfiles(profiles.isEmpty() ? new String[0] : profiles.split(","));
            new ConfigDataApplicationContextInitializer().initialize(application);
        }).withUserConfiguration(Setup.class);
    }

    private static void assertLoginAndRefresh(AccessTokens tokens, AuthSettings settings, long seconds)
            throws ParseException {
        AccountService accounts = mock(AccountService.class);
        LoginSessions sessions = mock(LoginSessions.class);
        when(accounts.loginOwner("owner@example.test", "password"))
                .thenReturn(new LoginSessions.Login(PRINCIPAL, "original-cookie", 10_800));
        when(sessions.rotate("original-cookie"))
                .thenReturn(new LoginSessions.Login(PRINCIPAL, "rotated-cookie", 10_800));
        AuthApiController controller = new AuthApiController(accounts, mock(EmailVerification.class), sessions,
                tokens, settings);

        ResponseEntity<ApiResponse<TokenResponse>> login = controller.ownerLogin(new AuthApiController.OwnerLogin("owner@example.test", "password"));
        ResponseEntity<ApiResponse<TokenResponse>> refresh = controller.refresh(ORIGIN, "original-cookie");
        assertLifetime(login.getBody().data(), seconds);
        assertLifetime(refresh.getBody().data(), seconds);
        assertThat(refresh.getHeaders().getFirst("Set-Cookie")).startsWith("stockflow_refresh=rotated-cookie;");
    }

    private static void assertLifetime(TokenResponse token, long seconds) throws ParseException {
        JWTClaimsSet claims = SignedJWT.parse(token.accessToken()).getJWTClaimsSet();
        assertThat(token.expiresIn()).isEqualTo(seconds);
        assertThat(Duration.between(claims.getIssueTime().toInstant(), claims.getExpirationTime().toInstant()))
                .isEqualTo(Duration.ofSeconds(seconds));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(AuthSettings.class)
    @Import(AccessTokens.class)
    static class Setup {
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-04T00:00:00Z"), ZoneOffset.UTC);
        }
    }
}
