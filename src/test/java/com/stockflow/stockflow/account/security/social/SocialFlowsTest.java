package com.stockflow.stockflow.account.security.social;


import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockflow.stockflow.account.enums.SocialProvider;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutorService;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import tools.jackson.databind.ObjectMapper;

@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class SocialFlowsTest {
    private LettuceConnectionFactory connection;
    private StringRedisTemplate redis;
    private SocialFlows first;
    private SocialFlows second;
    private String browser;

    @BeforeEach
    void setup() {
        URI uri = URI.create(System.getenv("REDIS_URL"));
        connection = new LettuceConnectionFactory(uri.getHost(), uri.getPort());
        connection.afterPropertiesSet();
        redis = new StringRedisTemplate(connection);
        first = new SocialFlows(redis, new ObjectMapper());
        second = new SocialFlows(redis, new ObjectMapper());
        browser = SocialFlows.newBrowser();
    }

    @AfterEach
    void cleanup() { redis.delete(SocialFlows.key(browser)); connection.destroy(); }

    private OAuth2AuthorizationRequest request(String state) {
        return OAuth2AuthorizationRequest.authorizationCode().authorizationUri("https://provider.example/authorize")
                .clientId("client").redirectUri("https://stockflow.example/api/auth/social/google/callback")
                .state(state).scope("openid", "email", "profile")
                .attributes(Map.of("registration_id", "google", "nonce", "private-nonce", "code_verifier", "private-verifier"))
                .additionalParameters(Map.of("nonce", "hashed-nonce")).build();
    }

    @Test
    void anotherServerConsumesTheRequestOnceAndPreservesOidcAttributes() throws Exception {
        first.start(browser, "google", request("first-state"));
        assertThat(redis.getExpire(SocialFlows.key(browser))).isBetween(595L, 600L);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<SocialFlows.Taken> a = pool.submit(() -> first.take(browser, "google", "first-state"));
            Future<SocialFlows.Taken> b = pool.submit(() -> second.take(browser, "google", "first-state"));
            SocialFlows.Taken one = a.get(); SocialFlows.Taken two = b.get();
            assertThat((one == null) != (two == null)).isTrue();
            SocialFlows.Taken winner = one == null ? two : one;
            assertThat(winner.request().<String>getAttribute("nonce")).isEqualTo("private-nonce");
            assertThat(winner.request().<String>getAttribute("code_verifier")).isEqualTo("private-verifier");
            assertThat(winner.request().getAdditionalParameters()).containsEntry("nonce", "hashed-nonce");
        }
    }

    @Test
    void olderCallbackCannotConsumeOrFinishTheLatestFlow() {
        SocialFlows.Context old = first.start(browser, "google", request("old-state"));
        first.take(browser, "google", "old-state");
        first.start(browser, "google", request("new-state"));
        assertThat(first.finish(old, null)).isFalse();
        assertThat(first.fail(old)).isFalse();
        assertThat(first.take(browser, "google", "old-state")).isNull();
        assertThat(second.take(browser, "google", "new-state")).isNotNull();
    }

    @Test
    void pendingSignupIsReservedOnceAndANewStartInvalidatesIt() {
        SocialFlows.Context flow = first.start(browser, "google", request("pending-state"));
        first.take(browser, "google", "pending-state");
        first.pending(flow, new SocialProfile(SocialProvider.GOOGLE, "subject", null, "점주"));
        assertThat(redis.getExpire(SocialFlows.key(browser))).isBetween(1195L, 1200L);
        SocialFlows.Reservation reservation = second.reserve(flow.signupCookie());
        assertThatThrownBy(() -> first.reserve(flow.signupCookie())).isInstanceOf(RuntimeException.class);
        first.release(reservation);
        SocialFlows.Reservation again = first.reserve(flow.signupCookie());
        second.start(browser, "naver", request("replacement-state"));
        assertThat(first.finish(flow, again.id())).isFalse();
        first.release(again);
        assertThat(second.take(browser, "naver", "replacement-state")).isNotNull();
    }

    @Test
    void expiredAndMismatchedStateCannotBeConsumed() {
        first.start(browser, "google", request("expiring-state"));
        assertThat(first.take(browser, "naver", "expiring-state")).isNull();
        assertThat(first.take(browser, "google", "changed-state")).isNull();
        redis.expire(SocialFlows.key(browser), Duration.ZERO);
        assertThat(first.take(browser, "google", "expiring-state")).isNull();
    }
}
