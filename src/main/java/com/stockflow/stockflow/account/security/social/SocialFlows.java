package com.stockflow.stockflow.account.security.social;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** 서버 간에 공유하는 최신 OAuth 흐름과 일회성 가입 예약을 Redis에서 원자적으로 관리한다. */
@Component
public class SocialFlows {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DefaultRedisScript<Long> START = number("""
            redis.call('DEL', KEYS[1])
            redis.call('HSET', KEYS[1], 'flow', ARGV[1], 'provider', ARGV[2], 'phase', 'authorize', 'request', ARGV[3])
            return redis.call('EXPIRE', KEYS[1], 600)
            """);
    private static final DefaultRedisScript<String> TAKE = string("""
            if redis.call('HGET', KEYS[1], 'flow') ~= ARGV[1]
               or redis.call('HGET', KEYS[1], 'provider') ~= ARGV[2]
               or redis.call('HGET', KEYS[1], 'phase') ~= 'authorize' then return nil end
            local value = redis.call('HGET', KEYS[1], 'request')
            if not value then return nil end
            if ARGV[3] == 'true' then
                redis.call('HSET', KEYS[1], 'phase', 'callback')
                redis.call('HDEL', KEYS[1], 'request')
            end
            return value
            """);
    private static final DefaultRedisScript<Long> CURRENT = number("""
            if redis.call('HGET', KEYS[1], 'flow') == ARGV[1]
               and redis.call('HGET', KEYS[1], 'provider') == ARGV[2]
               and redis.call('HGET', KEYS[1], 'phase') == ARGV[3] then return 1 end
            return 0
            """);
    private static final DefaultRedisScript<Long> PENDING = number("""
            if redis.call('HGET', KEYS[1], 'flow') ~= ARGV[1]
               or redis.call('HGET', KEYS[1], 'phase') ~= 'callback' then return 0 end
            redis.call('HSET', KEYS[1], 'phase', 'signup', 'profile', ARGV[2])
            return redis.call('EXPIRE', KEYS[1], 1200)
            """);
    private static final DefaultRedisScript<String> RESERVE = string("""
            if redis.call('HGET', KEYS[1], 'flow') ~= ARGV[1]
               or redis.call('HGET', KEYS[1], 'phase') ~= 'signup' then return nil end
            local value = redis.call('HGET', KEYS[1], 'profile')
            if not value then return nil end
            redis.call('HSET', KEYS[1], 'phase', 'reserved', 'reservation', ARGV[2])
            return value
            """);
    private static final DefaultRedisScript<Long> RELEASE = number("""
            if redis.call('HGET', KEYS[1], 'flow') ~= ARGV[1]
               or redis.call('HGET', KEYS[1], 'reservation') ~= ARGV[2] then return 0 end
            redis.call('HSET', KEYS[1], 'phase', 'signup', 'profile', ARGV[3])
            return redis.call('HDEL', KEYS[1], 'reservation')
            """);
    private static final DefaultRedisScript<Long> FINISH = number("""
            if redis.call('HGET', KEYS[1], 'flow') ~= ARGV[1] then return 0 end
            local phase = redis.call('HGET', KEYS[1], 'phase')
            if ARGV[2] == '' then
                if phase ~= 'callback' then return 0 end
            elseif phase ~= 'reserved' or redis.call('HGET', KEYS[1], 'reservation') ~= ARGV[2] then return 0 end
            redis.call('HSET', KEYS[1], 'phase', 'done')
            redis.call('HDEL', KEYS[1], 'request', 'profile')
            return 1
            """);
    private static final DefaultRedisScript<Long> FAIL = number("""
            if redis.call('HGET', KEYS[1], 'flow') ~= ARGV[1]
               or redis.call('HGET', KEYS[1], 'provider') ~= ARGV[2] then return 0 end
            local phase = redis.call('HGET', KEYS[1], 'phase')
            if phase ~= 'authorize' and phase ~= 'callback' then return 0 end
            redis.call('HSET', KEYS[1], 'phase', 'done')
            redis.call('HDEL', KEYS[1], 'request')
            return 1
            """);
    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    public SocialFlows(StringRedisTemplate redis, ObjectMapper json) { this.redis = redis; this.json = json; }

    public static String newBrowser() {
        byte[] value = new byte[32]; RANDOM.nextBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    public static boolean validBrowser(String value) { return value != null && value.matches("[A-Za-z0-9_-]{43}"); }
    public static boolean validFlow(String value) { return value != null && value.matches("[A-Za-z0-9_=-]{1,512}"); }

    public Context start(String browser, String provider, OAuth2AuthorizationRequest request) {
        Context context = new Context(browser, request.getState(), provider);
        redis.execute(START, List.of(key(browser)), context.flow(), provider, json.writeValueAsString(SavedRequest.of(request)));
        return context;
    }

    public Taken take(String browser, String provider, String state) { return read(browser, provider, state, true); }
    public Taken load(String browser, String provider, String state) { return read(browser, provider, state, false); }

    private Taken read(String browser, String provider, String state, boolean consume) {
        if (!validBrowser(browser) || !validFlow(state)) return null;
        String saved = redis.execute(TAKE, List.of(key(browser)), state, provider, Boolean.toString(consume));
        return saved == null ? null : new Taken(new Context(browser, state, provider), json.readValue(saved, SavedRequest.class).restore());
    }

    public boolean current(Context context, String phase) {
        return Long.valueOf(1).equals(redis.execute(CURRENT, List.of(key(context.browser())), context.flow(), context.provider(), phase));
    }

    public void pending(Context context, SocialProfile profile) {
        require(redis.execute(PENDING, List.of(key(context.browser())), context.flow(), json.writeValueAsString(profile)));
    }

    public Reservation reserve(String cookie) {
        String[] parts = cookie == null ? new String[0] : cookie.split("\\.", -1);
        if (parts.length != 2 || !validBrowser(parts[0]) || !validFlow(parts[1])) throw invalid();
        String reservation = UUID.randomUUID().toString();
        String saved = redis.execute(RESERVE, List.of(key(parts[0])), parts[1], reservation);
        if (saved == null) throw invalid();
        SocialProfile profile = json.readValue(saved, SocialProfile.class);
        return new Reservation(new Context(parts[0], parts[1], profile.provider().name().toLowerCase(java.util.Locale.ROOT)), reservation, profile);
    }

    public void release(Reservation reservation) {
        redis.execute(RELEASE, List.of(key(reservation.context().browser())), reservation.context().flow(), reservation.id(),
                json.writeValueAsString(reservation.profile()));
    }

    public boolean finish(Context context, String reservation) {
        return Long.valueOf(1).equals(redis.execute(FINISH, List.of(key(context.browser())), context.flow(), reservation == null ? "" : reservation));
    }

    public boolean fail(Context context) {
        return Long.valueOf(1).equals(redis.execute(FAIL, List.of(key(context.browser())), context.flow(), context.provider()));
    }

    static String key(String browser) {
        try { return "stockflow:social:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(browser.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException error) { throw new IllegalStateException("SHA-256 unavailable", error); }
    }

    private static void require(Long result) { if (!Long.valueOf(1).equals(result)) throw invalid(); }
    private static BusinessException invalid() { return new BusinessException(ErrorCode.UNAUTHENTICATED); }
    private static DefaultRedisScript<Long> number(String source) { return new DefaultRedisScript<>(source, Long.class); }
    private static DefaultRedisScript<String> string(String source) { return new DefaultRedisScript<>(source, String.class); }

    public record Context(String browser, String flow, String provider) {
        public String signupCookie() { return browser + "." + flow; }
    }
    public record Taken(Context context, OAuth2AuthorizationRequest request) {}
    public record Reservation(Context context, String id, SocialProfile profile) {}
    public record SavedRequest(String uri, String client, String redirect, Set<String> scopes, String state,
                               Map<String, Object> attributes, Map<String, Object> parameters) {
        static SavedRequest of(OAuth2AuthorizationRequest request) {
            return new SavedRequest(request.getAuthorizationUri(), request.getClientId(), request.getRedirectUri(), request.getScopes(),
                    request.getState(), request.getAttributes(), request.getAdditionalParameters());
        }
        OAuth2AuthorizationRequest restore() {
            return OAuth2AuthorizationRequest.authorizationCode().authorizationUri(uri).clientId(client).redirectUri(redirect)
                    .scopes(scopes).state(state).attributes(values -> values.putAll(attributes))
                    .additionalParameters(values -> values.putAll(parameters)).build();
        }
    }
}
