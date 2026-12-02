package com.stockflow.stockflow.account;

import com.stockflow.stockflow._core.config.AuthSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import javax.crypto.SecretKey;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;

/** Signs short-lived access tokens and validates claims using the current or previous key. */
@Component
public class AccessTokens {
    private static final String ISSUER = "stockflow";
    private static final Duration LIFETIME = Duration.ofMinutes(15);
    private final Clock clock;
    private final NimbusJwtEncoder encoder;
    private final NimbusJwtDecoder decoder;
    private final NimbusJwtDecoder previous;

    public AccessTokens(AuthSettings settings, Clock clock) {
        this.clock = clock;
        SecretKey key = AuthSettings.hmacKey(settings.signingKey());
        encoder = NimbusJwtEncoder.withSecretKey(key).build();
        decoder = decoder(key);
        previous = settings.previousSigningKey().isBlank() ? null
                : decoder(AuthSettings.hmacKey(settings.previousSigningKey()));
    }

    /** Creates a signed access token bound to one login. */
    public TokenResponse issue(AccountPrincipal principal) {
        Instant issuedAt = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer(ISSUER)
                .subject(Long.toString(principal.accountId())).claim("role", principal.role().name())
                .claim("sid", principal.sessionId()).claim("type", "access")
                .issuedAt(issuedAt).expiresAt(issuedAt.plus(LIFETIME)).build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        return new TokenResponse(token, LIFETIME.toSeconds());
    }

    /** Rejects expired, foreign and non-access tokens before consulting Redis. */
    public AccountPrincipal parse(String value) {
        Jwt jwt;
        try {
            jwt = decoder.decode(value);
        } catch (JwtException error) {
            if (previous == null) {
                throw error;
            }
            jwt = previous.decode(value);
        }
        try {
            String sessionId = jwt.getClaimAsString("sid");
            long accountId = Long.parseLong(jwt.getSubject());
            if (!"access".equals(jwt.getClaimAsString("type")) || jwt.getExpiresAt() == null
                    || !LoginSessions.validSessionId(sessionId) || accountId <= 0) {
                throw new JwtException("Invalid access claims");
            }
            return new AccountPrincipal(accountId, AccountRole.valueOf(jwt.getClaimAsString("role")), sessionId);
        } catch (IllegalArgumentException | NullPointerException error) {
            throw new JwtException("Invalid access claims");
        }
    }

    private NimbusJwtDecoder decoder(SecretKey key) {
        NimbusJwtDecoder result = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        JwtTimestampValidator timestamps = new JwtTimestampValidator(Duration.ZERO);
        timestamps.setClock(clock);
        result.setJwtValidator(new DelegatingOAuth2TokenValidator<>(timestamps, new JwtIssuerValidator(ISSUER)));
        return result;
    }

    /** Returns only the access token and its lifetime to the browser. */
    public record TokenResponse(String accessToken, long expiresIn) {}
}
