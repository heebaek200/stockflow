package com.stockflow.stockflow.account.security.social;


import com.stockflow.stockflow.account.enums.SocialProvider;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/** 라이브러리가 인증한 외부 계정에서 가입에 필요한 최소 정보만 보존한다. */
public record SocialProfile(SocialProvider provider, String subject, String email, String name) {
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    public SocialProfile {
        if (provider == null || subject == null || subject.isBlank() || subject.length() > 255) throw invalid();
        name = name == null || name.isBlank() ? "점주" : name.strip();
        if (name.length() > 100) throw invalid();
        email = email == null ? null : email.strip().toLowerCase(java.util.Locale.ROOT);
        if (email != null && (email.length() > 254 || !EMAIL.matcher(email).matches())) email = null;
    }

    /** Google의 검증된 ID 토큰만 이메일 확인의 근거로 사용한다. */
    public static SocialProfile google(OidcUser user) {
        OidcIdToken token = user.getIdToken();
        String email = Boolean.TRUE.equals(token.getClaims().get("email_verified")) ? token.getEmail() : null;
        return new SocialProfile(SocialProvider.GOOGLE, token.getSubject(), email, user.getFullName());
    }

    /** 네이버의 성공 코드와 중첩 응답을 검사하며 외부 식별자를 이메일과 구분한다. */
    public static SocialProfile naver(Map<String, Object> attributes) {
        if (!"00".equals(attributes.get("resultcode")) || !(attributes.get("response") instanceof Map<?, ?> values)) {
            throw invalid();
        }
        return new SocialProfile(SocialProvider.NAVER, text(values.get("id")), text(values.get("email")), text(values.get("name")));
    }

    private static String text(Object value) { return value instanceof String text ? text : null; }
    private static OAuth2AuthenticationException invalid() {
        return new OAuth2AuthenticationException(new OAuth2Error("invalid_user_info"));
    }
}
