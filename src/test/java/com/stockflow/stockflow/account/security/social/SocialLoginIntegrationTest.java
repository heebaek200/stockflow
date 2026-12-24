package com.stockflow.stockflow.account.security.social;

import com.stockflow.stockflow.account.OwnerFixture;


import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow.account.enums.SocialProvider;
import com.stockflow.stockflow.account.security.AccessTokens;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.account.service.EmailVerification;
import com.stockflow.stockflow.account.service.SocialAccounts;
import com.stockflow.stockflow.account.service.TestMailbox;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.CountDownLatch;
import java.util.Map;
import java.util.List;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.security.authentication.DefaultAuthenticationEventPublisher;
import org.springframework.http.HttpMethod;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.ApplicationListener;
import org.springframework.security.authentication.event.AbstractAuthenticationFailureEvent;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** 실제 OAuth2 필터와 모의 제공자 HTTP 통신을 통과하는 계약 검증이다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class SocialLoginIntegrationTest {
    static final AtomicReference<String> FAILURE = new AtomicReference<>();
    @TestConfiguration(proxyBeanMethods = false)
    static class FailureEvents {
        @Bean org.springframework.security.authentication.AuthenticationEventPublisher authenticationEvents(org.springframework.context.ApplicationEventPublisher publisher) {
            DefaultAuthenticationEventPublisher events = new org.springframework.security.authentication.DefaultAuthenticationEventPublisher(publisher);
            events.setDefaultAuthenticationFailureEvent(org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent.class);
            return events;
        }
        @Bean ApplicationListener<AbstractAuthenticationFailureEvent> failureEvents() {
            return event -> FAILURE.set(event.getException() instanceof org.springframework.security.oauth2.core.OAuth2AuthenticationException error
                    ? error.getError().getErrorCode() : event.getException().getClass().getSimpleName());
        }
    }
    static final ObjectMapper JSON = new ObjectMapper();
    static final RSAKey KEY;
    static final HttpServer PROVIDER;
    static final Map<String, Map<String, Object>> CODES = new ConcurrentHashMap<>();
    static final Map<String, Map<String, Object>> USERS = new ConcurrentHashMap<>();
    static final AtomicReference<Map<String, Object>> NAVER = new AtomicReference<>();
    static final AtomicReference<String> NAVER_STATE = new AtomicReference<>();
    static volatile CountDownLatch tokenEntered;
    static volatile CountDownLatch tokenReleased;
    static {
        try {
            KEY = new RSAKeyGenerator(2048).keyID("social-test-key").generate();
            PROVIDER = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            PROVIDER.createContext("/jwks", exchange -> {
                byte[] body = new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length); exchange.getResponseBody().write(body); exchange.close();
            });
            PROVIDER.createContext("/token", exchange -> {
                try {
                    Map<String,String> form = query(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                    Map<String,Object> claims = CODES.remove(form.get("code"));
                    if (claims == null) throw new IllegalArgumentException();
                    if (Boolean.TRUE.equals(claims.remove("pause"))) {
                        tokenEntered.countDown();
                        if (!tokenReleased.await(10, TimeUnit.SECONDS)) throw new IllegalStateException();
                    }
                    boolean badSignature = Boolean.TRUE.equals(claims.remove("bad_signature"));
                    String access = "mock-google-access-" + form.get("code");
                    USERS.put(access, claims);
                    JWTClaimsSet.Builder builder = new JWTClaimsSet.Builder().issuer(base()).subject((String) claims.get("sub"))
                            .audience("google-test-client").issueTime(Date.from(Instant.now()))
                            .expirationTime(Date.from(Instant.now().plusSeconds(300)));
                    claims.forEach(builder::claim);
                    SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(KEY.getKeyID()).build(), builder.build());
                    jwt.sign(new RSASSASigner(badSignature ? new RSAKeyGenerator(2048).generate() : KEY));
                    reply(exchange, 200, Map.of("access_token", access, "token_type", "Bearer", "expires_in", 300,
                            "scope", "openid", "id_token", jwt.serialize()));
                } catch (Exception error) { reply(exchange, 400, Map.of("error", "invalid_grant")); }
            });
            PROVIDER.createContext("/google-user", exchange -> {
                String access = exchange.getRequestHeaders().getFirst("Authorization").substring(7);
                reply(exchange, 200, USERS.get(access));
            });
            PROVIDER.createContext("/naver-token", exchange -> {
                Map<String,String> form = query(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                NAVER_STATE.set(form.get("state"));
                reply(exchange, 200, Map.of("access_token", "mock-naver-access", "token_type", "Bearer", "expires_in", 300));
            });
            PROVIDER.createContext("/naver-user", exchange -> reply(exchange, 200, NAVER.get()));
            PROVIDER.start();
        } catch (Exception error) { throw new ExceptionInInitializerError(error); }
    }
    static String base() { return "http://127.0.0.1:" + PROVIDER.getAddress().getPort(); }
    static void reply(com.sun.net.httpserver.HttpExchange exchange, int status, Object body) throws java.io.IOException {
        byte[] bytes = JSON.writeValueAsBytes(body);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length); exchange.getResponseBody().write(bytes); exchange.close();
    }
    static Map<String, String> query(String query) {
        Map<String,String> values = new HashMap<>();
        for (String pair : query.split("&")) {
            String[] parts = pair.split("=", 2);
            values.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8), parts.length == 2 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "");
        }
        return values;
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry properties) {
        for (String provider : List.of("google", "naver")) {
            String prefix = "stockflow.social." + provider + ".";
            properties.add(prefix + "client-id", () -> provider + "-test-client");
            properties.add(prefix + "client-secret", () -> "mock-secret");
            properties.add(prefix + "authorization-uri", () -> base() + "/authorize");
        }
        properties.add("stockflow.social.google.token-uri", () -> base() + "/token");
        properties.add("stockflow.social.google.issuer-uri", SocialLoginIntegrationTest::base);
        properties.add("stockflow.social.google.jwk-set-uri", () -> base() + "/jwks");
        properties.add("stockflow.social.google.user-info-uri", () -> base() + "/google-user");
        properties.add("stockflow.social.naver.token-uri", () -> base() + "/naver-token");
        properties.add("stockflow.social.naver.user-info-uri", () -> base() + "/naver-user");
    }
    @Autowired MockMvc mvc;
    @Autowired AuthSettings settings;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired SocialFlows flows;
    @Autowired SocialAccounts accounts;
    @Autowired EmailVerification verification;
    @Autowired TestMailbox mailbox;
    @Autowired AccessTokens tokens;
    @Autowired LoginSessions sessions;

    record Started(String provider, Cookie cookie, String state, String nonce) {}
    Started start(String provider, Cookie... cookies) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/auth/social/" + provider + "/start");
        if (cookies.length > 0) request.cookie(cookies);
        MvcResult result = mvc.perform(request)
                .andExpect(status().isFound()).andReturn();
        Map<String,String> params = query(URI.create(result.getResponse().getHeader("Location")).getRawQuery());
        Cookie cookie = result.getResponse().getCookie(SocialCookies.START);
        assertThat(cookie.getPath()).isEqualTo("/api/auth/social");
        assertThat(cookie.isHttpOnly() && cookie.getSecure()).isTrue();
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Lax");
        assertThat(cookie.getMaxAge()).isEqualTo(600);
        assertThat(result.getRequest().getSession(false)).isNull();
        return new Started(provider, cookie, params.get("state"), params.get("nonce"));
    }
    MvcResult callback(Started start, Map<String, Object> profile) throws Exception {
        String code = UUID.randomUUID().toString();
        if (start.provider.equals("google")) {
            Map<String,Object> claims = new HashMap<>(profile); claims.putIfAbsent("nonce", start.nonce); CODES.put(code, claims);
        } else NAVER.set(profile);
        return mvc.perform(get(settings.origin() + "/api/auth/social/" + start.provider + "/callback")
                        .cookie(start.cookie).param("state", start.state).param("code", code))
                .andExpect(status().isSeeOther()).andReturn();
    }
    long owner(MvcResult callback) throws Exception {
        assertThat(callback.getResponse().getHeader("Location")).as("OAuth failure code: %s", FAILURE.get()).isEqualTo("/login?social=success");
        Cookie refresh = callback.getResponse().getCookie("stockflow_refresh");
        assertThat(refresh.getMaxAge()).isEqualTo(604800);
        MvcResult result = mvc.perform(post("/api/auth/refresh").header("Origin", settings.origin()).cookie(refresh))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.expiresIn").value(900)).andReturn();
        String access = JSON.readTree(result.getResponse().getContentAsString()).at("/data/accessToken").asString();
        mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.role").value("OWNER"));
        assertThat(callback.getRequest().getSession(false)).isNull();
        return tokens.parse(access).accountId();
    }
    Map<String, Object> google(String subject, String email) {
        return Map.of("sub", subject, "email", email, "email_verified", true, "name", "구글 점주");
    }
    Map<String, Object> naver(String subject, String email) {
        Map<String,Object> response = new HashMap<>(); response.put("id", subject);
        if (email != null) response.put("email", email);
        return Map.of("resultcode", "00", "response", response);
    }

    @Test void googleAndNaverUseSeparateOwnersAndKeepExistingEmail() throws Exception {
        String id = UUID.randomUUID().toString(), email = id + "@example.test";
        String proof = proof(email);
        mvc.perform(post("/api/auth/owners/signup").contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(
                Map.of("email", email, "displayName", "직접 점주", "password", "valid-password-123", "verificationToken", proof))))
                .andExpect(status().isCreated());
        long direct = jdbc.queryForObject("SELECT id FROM owner WHERE email=? AND signup_method='EMAIL'", Long.class, email);
        long google = owner(callback(start("google"), google(id, email)));
        long naver = owner(callback(start("naver"), naver(id, email)));
        assertThat(Set.of(direct, google, naver)).hasSize(3);
        assertThat(owner(callback(start("google"), Map.of("sub", id, "email_verified", false)))).isEqualTo(google);
        assertThat(owner(callback(start("naver"), naver(id, "changed@example.test")))).isEqualTo(naver);
        assertThat(jdbc.queryForObject("SELECT email FROM owner WHERE id=?", String.class, naver)).isEqualTo(email);
        assertThat(jdbc.queryForObject("SELECT display_name FROM owner WHERE id=?", String.class, naver)).isEqualTo("점주");
        assertThat(NAVER_STATE.get()).isNotBlank();
    }

    @Test void missingEmailRequiresMatchingProofAndOneTimeSignup() throws Exception {
        MvcResult response = callback(start("google"), Map.of("sub", UUID.randomUUID().toString(), "email", "unverified@example.test", "email_verified", false));
        assertThat(response.getResponse().getHeader("Location")).isEqualTo("/login?social=email_required");
        Cookie cookie = response.getResponse().getCookie(SocialCookies.SIGNUP);
        assertThat(cookie.getPath()).isEqualTo("/api/auth/social");
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Strict");
        assertThat(cookie.getMaxAge()).isEqualTo(1200);
        String email = UUID.randomUUID() + "@example.test", proof = proof(email);
        complete(cookie, "other@example.test", proof).andExpect(status().isBadRequest());
        complete(cookie, email, "invalid").andExpect(status().isBadRequest());
        MvcResult completed = complete(cookie, email, proof).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.expiresIn").value(900)).andReturn();
        String access = JSON.readTree(completed.getResponse().getContentAsString()).at("/data/accessToken").asString();
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + access)).andExpect(status().isOk());
        assertThat(completed.getResponse().getCookie(SocialCookies.SIGNUP).getMaxAge()).isZero();
        complete(cookie, email, proof).andExpect(status().isUnauthorized());
        Cookie expired = callback(start("naver"), naver(UUID.randomUUID().toString(), null)).getResponse().getCookie(SocialCookies.SIGNUP);
        redis.expire(SocialFlows.key(expired.getValue().split("\\.")[0]), Duration.ZERO);
        complete(expired, email, proof).andExpect(status().isUnauthorized());
    }
    String proof(String email) {
        String id = verification.send(email);
        return verification.confirm(id, mailbox.takeCode(email).orElseThrow());
    }
    org.springframework.test.web.servlet.ResultActions complete(Cookie cookie, String email, String proof) throws Exception {
        return mvc.perform(post("/api/auth/social/complete").header("Origin", settings.origin()).cookie(cookie)
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(Map.of("email", email, "verificationToken", proof))));
    }

    @Test void invalidCallbacksAndProviderFailuresNeverCreateAccountsOrSessions() throws Exception {
        long before = jdbc.queryForObject("SELECT COUNT(*) FROM owner", Long.class);
        int sessions = redis.keys("stockflow:login:*").size();
        SocialLoginIntegrationTest.Started started = start("google");
        for (String state : List.of("changed", started.state)) {
            MockHttpServletRequestBuilder request = get(settings.origin() + "/api/auth/social/google/callback").cookie(started.cookie).param("state", state).param("code", "code");
            if (state.equals(started.state)) request.param("error", "access_denied");
            mvc.perform(request).andExpect(status().isSeeOther()).andExpect(header().string("Location", "/login?social=failed"));
        }
        mvc.perform(get("/api/auth/social/google/callback").cookie(started.cookie).param("code", "code"))
                .andExpect(status().isSeeOther()).andExpect(header().doesNotExist("Set-Cookie"));
        for (String error : List.of("access_denied", "temporarily_unavailable")) {
            SocialLoginIntegrationTest.Started flow = start("google");
            mvc.perform(get(settings.origin() + "/api/auth/social/google/callback").cookie(flow.cookie).param("state", flow.state).param("error", error))
                    .andExpect(status().isSeeOther()).andExpect(header().string("Location", "/login?social=" + (error.equals("access_denied") ? "cancelled" : "failed")));
        }
        SocialLoginIntegrationTest.Started expired = start("google"); redis.delete(SocialFlows.key(expired.cookie.getValue()));
        assertThat(callback(expired, google(UUID.randomUUID().toString(), "expired@example.test")).getResponse().getHeader("Location")).endsWith("failed");
        SocialLoginIntegrationTest.Started invalidNonce = start("google");
        Map<String,Object> claims = new HashMap<>(google(UUID.randomUUID().toString(), "nonce@example.test")); claims.put("nonce", "wrong");
        assertThat(callback(invalidNonce, claims).getResponse().getHeader("Location")).endsWith("failed");
        assertThat(callback(start("naver"), Map.of("resultcode", "99", "response", Map.of("id", "bad"))).getResponse().getHeader("Location")).endsWith("failed");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM owner", Long.class)).isEqualTo(before);
        assertThat(redis.keys("stockflow:login:*").size()).isEqualTo(sessions);
    }

    @Test void invalidGoogleSignatureIssuerAudienceExpiryAndNonceAreRejected() throws Exception {
        long before = jdbc.queryForObject("SELECT COUNT(*) FROM owner", Long.class);
        for (Map<String,Object> invalid : List.of(Map.<String, Object>of("bad_signature", true), Map.<String, Object>of("iss", "https://wrong.example"),
                Map.<String, Object>of("aud", "wrong-client"), Map.<String, Object>of("exp", Date.from(Instant.now().minusSeconds(600))),
                Map.<String, Object>of("nonce", "wrong-nonce"))) {
            SocialLoginIntegrationTest.Started started = start("google");
            Map<String,Object> claims = new HashMap<>(google(UUID.randomUUID().toString(), "invalid@example.test")); claims.putAll(invalid);
            MvcResult failed = callback(started, claims);
            assertThat(failed.getResponse().getHeader("Location")).isEqualTo("/login?social=failed");
            assertThat(failed.getResponse().getCookie("stockflow_refresh")).isNull();
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM owner", Long.class)).isEqualTo(before);
    }

    @Test void newerStartDuringCodeExchangePreventsOldAccountAndCookieCreation() throws Exception {
        long before = jdbc.queryForObject("SELECT COUNT(*) FROM owner", Long.class);
        SocialLoginIntegrationTest.Started old = start("google");
        tokenEntered = new CountDownLatch(1); tokenReleased = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            Future<MvcResult> pending = pool.submit(() -> {
                Map<String,Object> claims = new HashMap<>(google(UUID.randomUUID().toString(), "delayed@example.test")); claims.put("pause", true);
                return callback(old, claims);
            });
            try {
                assertThat(tokenEntered.await(5, TimeUnit.SECONDS)).isTrue();
                SocialLoginIntegrationTest.Started latest = start("google", old.cookie);
                assertThat(latest.state).isNotEqualTo(old.state);
            } finally { tokenReleased.countDown(); }
            MvcResult late = pending.get(10, TimeUnit.SECONDS);
            assertThat(late.getResponse().getHeader("Location")).isEqualTo("/login?social=failed");
            assertThat(late.getResponse().getHeaders("Set-Cookie")).isEmpty();
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM owner", Long.class)).isEqualTo(before);
    }

    @Test void newerStartProtectsCookiesFromLateCallbackAndInvalidatesPendingSignup() throws Exception {
        SocialLoginIntegrationTest.Started old = start("google");
        SocialLoginIntegrationTest.Started latest = start("google", old.cookie);
        MvcResult late = callback(old, google(UUID.randomUUID().toString(), "late@example.test"));
        assertThat(late.getResponse().getHeader("Location")).endsWith("failed");
        assertThat(late.getResponse().getHeaders("Set-Cookie")).isEmpty();
        MvcResult pending = callback(latest, Map.of("sub", UUID.randomUUID().toString(), "email_verified", false));
        Cookie signup = pending.getResponse().getCookie(SocialCookies.SIGNUP);
        SocialLoginIntegrationTest.Started replacement = start("naver", signup);
        assertThat(replacement.cookie.getValue()).isEqualTo(old.cookie.getValue());
        complete(signup, "missing@example.test", "not-verified").andExpect(status().isUnauthorized());
        owner(callback(replacement, naver(UUID.randomUUID().toString(), "new@example.test")));
        MvcResult replay = callback(replacement, naver(UUID.randomUUID().toString(), "replay@example.test"));
        assertThat(replay.getResponse().getHeader("Location")).endsWith("failed");
        assertThat(replay.getResponse().getHeaders("Set-Cookie")).isEmpty();
    }

    @Test void simultaneousSignupOfOneExternalIdentityLeavesOneCompleteOwner() throws Exception {
        String subject = UUID.randomUUID().toString();
        SocialLoginIntegrationTest.Started a = start("google");
        SocialLoginIntegrationTest.Started b = start("google");
        SocialFlows.Context ca = flows.take(a.cookie.getValue(), "google", a.state).context();
        SocialFlows.Context cb = flows.take(b.cookie.getValue(), "google", b.state).context();
        CountDownLatch gate = new CountDownLatch(1);
        long before = jdbc.queryForObject("SELECT COUNT(*) FROM owner", Long.class);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<LoginSessions.Login> one = pool.submit(() -> { gate.await(); return accounts.login(new SocialProfile(SocialProvider.GOOGLE, subject, "race@example.test", null), ca); });
            Future<LoginSessions.Login> two = pool.submit(() -> { gate.await(); return accounts.login(new SocialProfile(SocialProvider.GOOGLE, subject, "race@example.test", null), cb); });
            gate.countDown();
            assertThat(one.get(10, TimeUnit.SECONDS).principal().accountId()).isEqualTo(two.get(10, TimeUnit.SECONDS).principal().accountId());
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM owner", Long.class)).isEqualTo(before + 1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM owner_social_identity WHERE provider_subject=?", Long.class, subject)).isEqualTo(1);
    }

    @Test void publicSocialPathsKeepMethodAndOriginGuards() throws Exception {
        mvc.perform(get("/api/auth/social/unsupported/start")).andExpect(status().isNotFound());
        mvc.perform(post("/api/auth/social/google/start")).andExpect(status().isMethodNotAllowed());
        mvc.perform(post("/api/auth/social/complete").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"a@example.test\",\"verificationToken\":\"proof\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(get("/api/auth/private-social")).andExpect(status().isUnauthorized());
    }

    @Test void unsupportedSocialMethodsDoNotConsumeStateOrCreateAccountsAndSessions() throws Exception {
        for (String provider : List.of("google", "naver")) {
            SocialLoginIntegrationTest.Started started = start(provider);
            SocialFlows.Context context = new SocialFlows.Context(started.cookie.getValue(), started.state, provider);
            long ownersBefore = jdbc.queryForObject("SELECT COUNT(*) FROM owner", Long.class);
            int sessionsBefore = redis.keys("stockflow:login:*").size();
            String code = UUID.randomUUID().toString();
            if (provider.equals("google")) {
                Map<String,Object> claims = new HashMap<>(google(UUID.randomUUID().toString(), "method@example.test"));
                claims.put("nonce", started.nonce); CODES.put(code, claims);
            } else NAVER.set(naver(UUID.randomUUID().toString(), "method@example.test"));
            for (String endpoint : List.of("callback", "start")) {
                for (HttpMethod method : List.of(org.springframework.http.HttpMethod.POST, org.springframework.http.HttpMethod.PUT,
                        org.springframework.http.HttpMethod.PATCH, org.springframework.http.HttpMethod.DELETE,
                        org.springframework.http.HttpMethod.OPTIONS, org.springframework.http.HttpMethod.HEAD)) {
                    ResultActions result = mvc.perform(request(method, URI.create(settings.origin() + "/api/auth/social/" + provider + "/" + endpoint))
                                    .cookie(started.cookie).param("state", started.state).param("code", code))
                            .andExpect(status().isMethodNotAllowed()).andExpect(header().string(HttpHeaders.ALLOW, "GET"))
                            .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE)).andExpect(header().doesNotExist(HttpHeaders.LOCATION));
                    if (method != org.springframework.http.HttpMethod.HEAD) {
                        result.andExpect(jsonPath("$.status").value(405)).andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"))
                                .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()))
                                .andExpect(jsonPath("$.errors").isEmpty()).andExpect(jsonPath("$.traceId").isNotEmpty());
                    }
                    assertThat(flows.current(context, "authorize")).isTrue();
                    assertThat(flows.load(context.browser(), provider, context.flow())).isNotNull();
                    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM owner", Long.class)).isEqualTo(ownersBefore);
                    assertThat(redis.keys("stockflow:login:*").size()).isEqualTo(sessionsBefore);
                }
            }
            // 잘못된 메서드를 거절한 뒤에도 원래 GET 콜백에서 상태를 사용할 수 있다.
            owner(callback(started, provider.equals("google") ? google(UUID.randomUUID().toString(), "valid-method@example.test")
                    : naver(UUID.randomUUID().toString(), "valid-method@example.test")));
            CODES.remove(code);
        }
    }

    @Test void callbackBehindHttpsTerminatingProxyUsesConfiguredOrigin() throws Exception {
        SocialLoginIntegrationTest.Started started = start("google");
        String code = UUID.randomUUID().toString();
        Map<String,Object> claims = new HashMap<>(google(UUID.randomUUID().toString(), "proxy@example.test")); claims.put("nonce", started.nonce);
        CODES.put(code, claims);
        MvcResult result = mvc.perform(get("http://127.0.0.1:8080/api/auth/social/google/callback")
                        .cookie(started.cookie).param("state", started.state).param("code", code))
                .andExpect(status().isSeeOther()).andReturn();
        owner(result);
    }

    /** 제공자 인증 자체는 기존 검증을 사용하고 기존 계정 조회 모듈의 소유 범위만 확인한다. */
    @Test void sameEmailAccountsKeepStoreAndEntitlementScopeIsolated() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        List<Long> ownerIds = new ArrayList<>();
        List<Long> storeIds = new ArrayList<>();
        for (String method : List.of("EMAIL", "GOOGLE", "NAVER")) {
            jdbc.update("""
                    INSERT INTO owner (id, email, signup_method, password_hash, display_name, created_at, updated_at)
                    VALUES (?, ?, ?, ?, '범위 검증 점주', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                    """, OwnerFixture.nextId(jdbc), email, method, method.equals("EMAIL") ? "unused-fixture-password" : null);
            long owner = jdbc.queryForObject("SELECT id FROM owner WHERE email=? AND signup_method=?", Long.class, email, method);
            ownerIds.add(owner);
            jdbc.update("INSERT INTO store (owner_id, name, created_at, updated_at) VALUES (?, '범위 검증 점포', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))", owner);
            storeIds.add(jdbc.queryForObject("SELECT id FROM store WHERE owner_id=?", Long.class, owner));
        }
        // 직접 가입은 구매 이력 없음, Google은 활성, 네이버는 만료된 이용권으로 구분한다.
        for (int index : List.of(1, 2)) {
            String order = UUID.randomUUID().toString();
            long owner = ownerIds.get(index);
            jdbc.update("""
                    INSERT INTO payment (owner_id, provider_code, request_key, merchant_order_id, amount, status, requested_at, approved_at)
                    VALUES (?, 'KAKAOPAY', ?, ?, 1000, 'APPROVED', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                    """, owner, order, order);
            long payment = jdbc.queryForObject("SELECT id FROM payment WHERE merchant_order_id=?", Long.class, order);
            jdbc.update("""
                    INSERT INTO entitlement (owner_id, payment_id, acquired_at, starts_at, expires_at)
                    VALUES (?, ?, UTC_TIMESTAMP(6) - INTERVAL 2 DAY, UTC_TIMESTAMP(6) - INTERVAL 2 DAY,
                            TIMESTAMPADD(DAY, ?, UTC_TIMESTAMP(6)))
                    """, owner, payment, index == 1 ? 1 : -1);
        }
        assertThat(new HashSet<>(ownerIds)).hasSize(3);
        List<String> expected = List.of("NOT_PURCHASED", "ACTIVE", "INACTIVE");
        for (int index = 0; index < ownerIds.size(); index++) {
            LoginSessions.Login login = sessions.start(ownerIds.get(index), AccountRole.OWNER);
            try {
                MvcResult result = mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tokens.issue(login.principal()).accessToken()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.accountId").value(ownerIds.get(index)))
                        .andExpect(jsonPath("$.data.ownerContext.entitlementState").value(expected.get(index)))
                        .andExpect(jsonPath("$.data.entitlementActive").value(index == 1)).andReturn();
                JsonNode stores = JSON.readTree(result.getResponse().getContentAsString()).at("/data/ownerContext/activeStoreIds");
                assertThat(stores.isArray()).isTrue();
                assertThat(stores.size()).isEqualTo(1);
                assertThat(stores.get(0).asLong()).isEqualTo(storeIds.get(index));
            } finally { sessions.revoke(login.principal()); }
        }
    }

    @Test void tamperedSignupStateCannotCreateAccountOrConsumeEmailProof() throws Exception {
        SocialLoginIntegrationTest.Started started = start("google");
        SocialFlows.Context context = flows.take(started.cookie.getValue(), "google", started.state).context();
        flows.pending(context, new SocialProfile(SocialProvider.GOOGLE, UUID.randomUUID().toString(), null, null));
        Cookie valid = new Cookie(SocialCookies.SIGNUP, context.signupCookie());
        String email = UUID.randomUUID() + "@example.test";
        String proof = proof(email);
        long before = jdbc.queryForObject("SELECT COUNT(*) FROM owner", Long.class);
        int sessionCount = redis.keys("stockflow:login:*").size();
        for (String value : List.of("malformed", SocialFlows.newBrowser() + "." + context.flow(), context.browser() + ".changed-state")) {
            complete(new Cookie(SocialCookies.SIGNUP, value), email, proof).andExpect(status().isUnauthorized())
                    .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM owner", Long.class)).isEqualTo(before);
        assertThat(redis.keys("stockflow:login:*").size()).isEqualTo(sessionCount);
        complete(valid, email, proof).andExpect(status().isCreated());
    }
}
