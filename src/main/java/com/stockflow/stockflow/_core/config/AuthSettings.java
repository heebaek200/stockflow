package com.stockflow.stockflow._core.config;

import java.net.URI;
import java.util.Base64;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 인증 출처와 환경에서 전달받는 키를 바인딩한다. */
@ConfigurationProperties("stockflow.auth")
public record AuthSettings(URI origin, String signingKey, String previousSigningKey,
                           String verificationKey, String mailFrom) {

    /** 환경 키를 최소 32바이트의 HMAC 키로 해석한다. */
    public static SecretKey hmacKey(String encoded) {
        byte[] bytes = Base64.getDecoder().decode(encoded);
        if (bytes.length < 32) {
            throw new IllegalArgumentException("An authentication key must contain at least 32 bytes");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }
}
