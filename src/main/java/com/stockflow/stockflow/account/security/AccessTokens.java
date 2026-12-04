package com.stockflow.stockflow.account.security;

import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow.account.dto.TokenResponse;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import javax.crypto.SecretKey;
import org.springframework.core.env.Environment;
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

/** 단기 액세스 토큰에 서명하고 현재 키 또는 이전 키로 서명과 클레임을 검증한다. */
@Component
public class AccessTokens {
    private static final String ISSUER = "stockflow";
    private final Clock clock;
    private final Duration lifetime;
    private final NimbusJwtEncoder encoder;
    private final NimbusJwtDecoder decoder;
    private final NimbusJwtDecoder previous;

    public AccessTokens(AuthSettings settings, Clock clock, Environment environment) {
        this.clock = clock;
        lifetime = settings.accessTokenLifetime(environment.getActiveProfiles());
        try {
            // JWT 인코더가 만료 시각을 밀리초 기반 Date로 변환할 수 있는 범위인지 시작 시 확인한다.
            clock.instant().plus(lifetime).toEpochMilli();
        } catch (DateTimeException | ArithmeticException error) {
            throw new IllegalArgumentException("JWT_ACCESS_TOKEN_TTL is too large for a JWT expiration timestamp", error);
        }
        SecretKey key = AuthSettings.hmacKey(settings.signingKey());
        encoder = NimbusJwtEncoder.withSecretKey(key).build();
        decoder = decoder(key);
        previous = settings.previousSigningKey().isBlank() ? null
                : decoder(AuthSettings.hmacKey(settings.previousSigningKey()));
    }

    /** 한 로그인 상태에 연결된 서명된 액세스 토큰을 발급한다. */
    public TokenResponse issue(AccountPrincipal principal) {
        Instant issuedAt = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer(ISSUER)
                .subject(Long.toString(principal.accountId())).claim("role", principal.role().name())
                .claim("sid", principal.sessionId()).claim("type", "access")
                .issuedAt(issuedAt).expiresAt(issuedAt.plus(lifetime)).build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        return new TokenResponse(token, lifetime.toSeconds());
    }

    /** Redis를 조회하기 전에 만료된 토큰, 발급자가 다른 토큰, 액세스 용도가 아닌 토큰을 거절한다. */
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
}
