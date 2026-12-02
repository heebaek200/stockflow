package com.stockflow.stockflow.account;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/** Owns the shared login lifecycle and atomic refresh-token rotation. */
@Component
public class LoginSessions {
    private static final long IDLE_SECONDS = Duration.ofHours(3).toSeconds();
    private static final Pattern SID = Pattern.compile("[a-f0-9-]{36}");
    private static final Pattern SECRET = Pattern.compile("[a-zA-Z0-9_-]{43}");
    private static final DefaultRedisScript<Long> START = new DefaultRedisScript<>("""
            redis.call('HSET', KEYS[1], 'id', ARGV[1], 'role', ARGV[2], 'hash', ARGV[3],
                       'version', 0, 'activity', ARGV[4])
            return redis.call('EXPIRE', KEYS[1], ARGV[5])
            """, Long.class);
    private static final DefaultRedisScript<Long> CHECK = new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[1], 'id') ~= ARGV[1]
                or redis.call('HGET', KEYS[1], 'role') ~= ARGV[2] then return 0 end
            if ARGV[3] == 'true' then
                redis.call('HSET', KEYS[1], 'activity', ARGV[4])
                redis.call('EXPIRE', KEYS[1], ARGV[5])
            end
            return 1
            """, Long.class);
    private static final DefaultRedisScript<String> ROTATE = new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[1], 'hash') ~= ARGV[1] then return nil end
            redis.call('HSET', KEYS[1], 'hash', ARGV[2])
            redis.call('HINCRBY', KEYS[1], 'version', 1)
            return redis.call('HGET', KEYS[1], 'id') .. ':' ..
                   redis.call('HGET', KEYS[1], 'role') .. ':' .. redis.call('PTTL', KEYS[1])
            """, String.class);
    private static final DefaultRedisScript<Long> END_WITH_COOKIE = new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[1], 'hash') ~= ARGV[1] then return 0 end
            return redis.call('DEL', KEYS[1])
            """, Long.class);
    private final StringRedisTemplate redis;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public LoginSessions(StringRedisTemplate redis, Clock clock) {
        this.redis = redis;
        this.clock = clock;
    }

    /** Starts a login that can be shared by application servers. */
    public Login start(long accountId, AccountRole role) {
        String sid = UUID.randomUUID().toString();
        String secret = tokenSecret();
        redis.execute(START, List.of(key(sid)), Long.toString(accountId), role.name(), hash(secret),
                activity(), Long.toString(IDLE_SECONDS));
        return new Login(new AccountPrincipal(accountId, role, sid), sid + "." + secret, IDLE_SECONDS);
    }

    /** Checks the Redis login and extends it only after foreground user activity. */
    public boolean isActive(AccountPrincipal principal, boolean activity) {
        Long result = redis.execute(CHECK, List.of(key(principal.sessionId())), Long.toString(principal.accountId()),
                principal.role().name(), Boolean.toString(activity), activity(), Long.toString(IDLE_SECONDS));
        return Long.valueOf(1).equals(result);
    }

    /** Rotates an existing refresh token in one Redis operation without extending idle time. */
    public Login rotate(String value) {
        String[] token = parse(value);
        String next = tokenSecret();
        String result = redis.execute(ROTATE, List.of(key(token[0])), hash(token[1]), hash(next));
        if (result == null) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        String[] fields = result.split(":");
        long maxAge = Math.max(0, Long.parseLong(fields[2]) / 1000);
        return new Login(new AccountPrincipal(Long.parseLong(fields[0]), AccountRole.valueOf(fields[1]), token[0]),
                token[0] + "." + next, maxAge);
    }

    /** Invalidates a login identified by an authenticated access token. */
    public void revoke(AccountPrincipal principal) {
        redis.delete(key(principal.sessionId()));
    }

    /** Invalidates a login only when the cookie still matches its current refresh token. */
    public void revoke(String value) {
        String[] token = parse(value);
        Long result = redis.execute(END_WITH_COOKIE, List.of(key(token[0])), hash(token[1]));
        if (!Long.valueOf(1).equals(result)) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
    }

    static boolean validSessionId(String sid) {
        return sid != null && SID.matcher(sid).matches();
    }

    private static String[] parse(String value) {
        if (value != null && value.length() == 80) {
            String[] parts = value.split("\\.", -1);
            if (parts.length == 2 && validSessionId(parts[0]) && SECRET.matcher(parts[1]).matches()) {
                return parts;
            }
        }
        throw new BusinessException(ErrorCode.UNAUTHENTICATED);
    }

    private static String key(String sid) {
        return "stockflow:login:" + sid;
    }

    private String activity() {
        return Long.toString(clock.millis());
    }

    private String tokenSecret() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String secret) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(bytes);
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 unavailable", error);
        }
    }

    /** Carries credentials to the controller so they can use separate transports. */
    public record Login(AccountPrincipal principal, String refreshCookie, long maxAgeSeconds) {}
}
