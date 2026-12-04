package com.stockflow.stockflow._core.config;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockflow.stockflow.account.security.AccessTokens;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.security.LoginSessions;
import jakarta.servlet.Filter;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockServletContext;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;

class SecurityConfigurationTest {
    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;
    private LoginSessions sessions;
    private AccountPrincipal principal;
    private String token;

    @BeforeEach
    void setup() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(Setup.class);
        context.refresh();
        sessions = context.getBean(LoginSessions.class);
        principal = new AccountPrincipal(21, AccountRole.OWNER, UUID.randomUUID().toString());
        token = context.getBean(AccessTokens.class).issue(principal).accessToken();
        when(sessions.isActive(any(), anyBoolean())).thenReturn(true);
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
    }

    @AfterEach
    void close() { context.close(); }

    @Test
    void publicAuthPathAllowsUnsupportedMethodToReachMvcEvenWithInvalidBearerToken() throws Exception {
        mvc.perform(post("/api/auth/owners/login").header("Authorization", "invalid"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/auth/owners/login"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/auth/owners/login").header("Authorization", "invalid"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/auth/owners/login").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        verify(sessions, never()).isActive(any(), anyBoolean());
    }

    @Test
    void newlyAddedAuthApiIsAuthenticatedByJwt() throws Exception {
        mvc.perform(get("/api/auth/session-probe")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/session-probe").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        verify(sessions).isActive(principal, true);
    }

    @Test
    void automaticNotificationsDoNotCountAsActivity() throws Exception {
        mvc.perform(get("/api/notifications").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
        verify(sessions).isActive(principal, false);
    }

    @Test
    void inactiveLoginAndRedisFailureKeepTheExistingEnvelope() throws Exception {
        when(sessions.isActive(any(), anyBoolean())).thenReturn(false);
        mvc.perform(get("/api/auth/session-probe").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.data").isEmpty()).andExpect(jsonPath("$.errors").isArray());
        when(sessions.isActive(any(), anyBoolean())).thenThrow(new DataAccessResourceFailureException("offline"));
        mvc.perform(get("/api/auth/session-probe").header("Authorization", "Bearer " + token))
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfiguration.class, Probe.class})
    static class Setup {
        @Bean LoginSessions sessions() { return mock(LoginSessions.class); }
        @Bean ObjectMapper mapper() { return new ObjectMapper(); }
        @Bean AccessTokens tokens() {
            String key = Base64.getEncoder().encodeToString(new byte[32]);
            MockEnvironment environment = new MockEnvironment();
            environment.setActiveProfiles("local");
            AuthSettings settings = new AuthSettings(URI.create("https://stockflow.example.test"),
                    key, "", key, "", Duration.ofHours(12));
            return new AccessTokens(settings, Clock.systemUTC(), environment);
        }
    }

    @RestController
    static class Probe {
        @PostMapping("/api/auth/owners/login") Map<String, Boolean> login() { return Map.of("ok", true); }
        @GetMapping({"/api/auth/owners/login", "/api/auth/session-probe", "/api/notifications"})
        Map<String, Boolean> authenticated() { return Map.of("ok", true); }
    }
}
