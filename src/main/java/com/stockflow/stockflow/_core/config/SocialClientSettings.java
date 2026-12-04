package com.stockflow.stockflow._core.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 외부 제공자의 자격 증명과 테스트에서 교체 가능한 서버 엔드포인트를 바인딩한다. */
@ConfigurationProperties("stockflow.social")
public record SocialClientSettings(Client google, Client naver) {
    public record Client(String clientId, String clientSecret, String authorizationUri, String tokenUri,
                         String userInfoUri, String issuerUri, String jwkSetUri) {
        public boolean configured() { return clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank(); }
    }
}
