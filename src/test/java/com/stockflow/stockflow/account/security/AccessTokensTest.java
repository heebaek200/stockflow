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
import org.springframework.security.oauth2.jwt.JwtException;

class AccessTokensTest {
    private static final Instant NOW = Instant.parse("2026-12-03T00:00:00Z");

    @Test
    void verifiesTokensWithThePreviousKeyUntilTheirOriginalExpiry() {
        String previous = key();
        String active = key();
        Clock issuance = Clock.fixed(NOW, ZoneOffset.UTC);
        AccessTokens writer = tokens(previous, "", issuance);
        AccountPrincipal principal = new AccountPrincipal(19, AccountRole.OWNER, UUID.randomUUID().toString());
        String accessToken = writer.issue(principal).accessToken();

        assertThat(tokens(active, previous, issuance).parse(accessToken)).isEqualTo(principal);
        assertThatThrownBy(() -> tokens(active, "", issuance).parse(accessToken)).isInstanceOf(JwtException.class);
        Clock expired = Clock.fixed(NOW.plus(Duration.ofMinutes(15)).plusSeconds(1), ZoneOffset.UTC);
        assertThatThrownBy(() -> tokens(active, previous, expired).parse(accessToken)).isInstanceOf(JwtException.class);
    }

    private static AccessTokens tokens(String active, String previous, Clock clock) {
        return new AccessTokens(new AuthSettings(URI.create("https://stockflow.example"), active, previous, active, ""), clock);
    }

    private static String key() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
