package com.stockflow.stockflow._core.config;

import java.net.URI;
import java.time.Duration;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 인증 출처, 키, 액세스 토큰 설정을 바인딩한다. */
@ConfigurationProperties("stockflow.auth")
public record AuthSettings(URI origin, String signingKey, String previousSigningKey,
                           String verificationKey, String mailFrom, Duration accessTokenTtl) {
    private static final Duration NON_LOCAL_ACCESS_TOKEN_TTL = Duration.ofMinutes(15);

    /** local만 활성화했을 때 바인딩된 액세스 토큰 유효 시간을 적용한다. */
    public Duration accessTokenLifetime(String[] activeProfiles) {
        if (activeProfiles.length != 1 || !"local".equals(activeProfiles[0])) {
            return NON_LOCAL_ACCESS_TOKEN_TTL;
        }
        if (accessTokenTtl == null || accessTokenTtl.toSeconds() <= 0 || accessTokenTtl.getNano() != 0) {
            throw new IllegalArgumentException(
                    "JWT_ACCESS_TOKEN_TTL (stockflow.auth.access-token-ttl) must be a positive whole number of seconds");
        }
        return accessTokenTtl;
    }

    /** 환경 키를 최소 32바이트의 HMAC 키로 해석한다. */
    public static SecretKey hmacKey(String encoded) {
        byte[] bytes = Base64.getDecoder().decode(encoded);
        if (bytes.length < 32) {
            throw new IllegalArgumentException("An authentication key must contain at least 32 bytes");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }
}
