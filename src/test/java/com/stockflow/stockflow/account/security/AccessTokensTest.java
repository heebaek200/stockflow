package com.stockflow.stockflow.account.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockflow.stockflow._core.config.AuthSettings;
import java.net.URI;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.oauth2.jwt.JwtException;

class AccessTokensTest {
    private static final Instant NOW = Instant.parse("2026-12-03T00:00:00Z");

    @Test
    void verifiesTokensWithThePreviousKeyUntilTheirOriginalExpiry() {
        String previous = key();
        String active = key();
        Clock issuance = Clock.fixed(NOW, ZoneOffset.UTC);
        AccessTokens writer = tokens(previous, "", issuance, Duration.ofMinutes(15));
        AccountPrincipal principal = new AccountPrincipal(19, AccountRole.OWNER, UUID.randomUUID().toString());
        String accessToken = writer.issue(principal).accessToken();

        Duration updatedTtl = Duration.ofSeconds(10);
        Clock beforeExpiry = Clock.fixed(NOW.plusSeconds(900).minusMillis(1), ZoneOffset.UTC);
        assertThat(tokens(active, previous, beforeExpiry, updatedTtl).parse(accessToken)).isEqualTo(principal);
        assertThatThrownBy(() -> tokens(active, "", issuance, updatedTtl).parse(accessToken))
                .isInstanceOf(JwtException.class);
        Clock expired = Clock.fixed(NOW.plusSeconds(900).plusMillis(1), ZoneOffset.UTC);
        assertThatThrownBy(() -> tokens(active, previous, expired, updatedTtl).parse(accessToken))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void aTenSecondTokenUsesItsOwnExpiryEvenAfterTheConfiguredLifetimeIncreases() {
        String key = key();
        Duration shortTtl = Duration.ofSeconds(10);
        AccountPrincipal principal = new AccountPrincipal(19, AccountRole.OWNER, UUID.randomUUID().toString());
        String token = tokens(key, "", Clock.fixed(NOW, ZoneOffset.UTC), shortTtl).issue(principal).accessToken();

        Clock beforeExpiry = Clock.fixed(NOW.plusSeconds(10).minusMillis(1), ZoneOffset.UTC);
        assertThat(tokens(key, "", beforeExpiry, Duration.ofHours(12)).parse(token)).isEqualTo(principal);
        Clock afterExpiry = Clock.fixed(NOW.plusSeconds(10).plusMillis(1), ZoneOffset.UTC);
        assertThatThrownBy(() -> tokens(key, "", afterExpiry, Duration.ofHours(12)).parse(token))
                .isInstanceOf(JwtException.class);
    }

    private static AccessTokens tokens(String active, String previous, Clock clock, Duration lifetime) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("local");
        AuthSettings settings = new AuthSettings(URI.create("https://stockflow.example"),
                active, previous, active, "", lifetime);
        return new AccessTokens(settings, clock, environment);
    }

    private static String key() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
