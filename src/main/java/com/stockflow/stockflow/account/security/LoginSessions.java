package com.stockflow.stockflow.account.security;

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

/** 서버가 공유하는 로그인 상태의 수명과 갱신 토큰의 원자적 교체를 관리한다. */
@Component
public class LoginSessions {
    private static final long IDLE_SECONDS = Duration.ofHours(3).toSeconds();
    private static final Pattern SID = Pattern.compile("[a-f0-9-]{36}");
    private static final Pattern SECRET = Pattern.compile("[a-zA-Z0-9_-]{43}");
    private static final DefaultRedisScript<Long> START = new DefaultRedisScript<>("""
            redis.call('HSET', KEYS[1], 'id', ARGV[1], 'role', ARGV[2], 'hash', ARGV[3],
                       'version', 0, 'activity', ARGV[4], 'authVersion', ARGV[6])
            return redis.call('EXPIRE', KEYS[1], ARGV[5])
            """, Long.class);
    private static final DefaultRedisScript<Long> CHECK = new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[1], 'id') ~= ARGV[1]
                or redis.call('HGET', KEYS[1], 'role') ~= ARGV[2] then return 0 end
            local version = redis.call('HGET', KEYS[1], 'authVersion')
            if ARGV[2] == 'OWNER' and (not version or version == '') then version = '0' end
            if version ~= ARGV[6] then return 0 end
            if ARGV[3] == 'true' then
                redis.call('HSET', KEYS[1], 'activity', ARGV[4])
                redis.call('EXPIRE', KEYS[1], ARGV[5])
            end
            return 1
            """, Long.class);
    private static final DefaultRedisScript<String> REFRESH_IDENTITY = new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[1], 'hash') ~= ARGV[1] then return nil end
            return redis.call('HGET', KEYS[1], 'id') .. ':' .. redis.call('HGET', KEYS[1], 'role')
                   .. ':' .. (redis.call('HGET', KEYS[1], 'authVersion') or '')
            """, String.class);
    private static final DefaultRedisScript<String> ROTATE = new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[1], 'hash') ~= ARGV[1] then return nil end
            if redis.call('HGET', KEYS[1], 'id') ~= ARGV[3]
                or redis.call('HGET', KEYS[1], 'role') ~= ARGV[4] then return nil end
            local version = redis.call('HGET', KEYS[1], 'authVersion')
            if ARGV[4] == 'OWNER' and (not version or version == '') then version = '0' end
            if version ~= ARGV[5] then return nil end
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
    private final StaffAuthentication staffAuthentication;
    private final OwnerAuthentication ownerAuthentication;
    private final SecureRandom random = new SecureRandom();

    public LoginSessions(StringRedisTemplate redis, Clock clock, StaffAuthentication staffAuthentication,
            OwnerAuthentication ownerAuthentication) {
        this.redis = redis;
        this.clock = clock;
        this.staffAuthentication = staffAuthentication;
        this.ownerAuthentication = ownerAuthentication;
    }

    /** 여러 애플리케이션 서버에서 공유할 로그인 상태를 생성한다. */
    public Login start(long accountId, AccountRole role) {
        Long version = currentVersion(accountId, role);
        if (version == null) throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        return start(accountId, role, Long.toString(version));
    }

    /** 검증한 자격 정보와 함께 읽은 버전을 보존해 지연된 로그인을 최신 버전으로 승격하지 않는다. */
    public Login startStaff(long accountId, long authVersion) {
        return start(accountId, AccountRole.STAFF, Long.toString(authVersion));
    }

    public Login startOwner(long accountId, long authVersion) {
        return start(accountId, AccountRole.OWNER, Long.toString(authVersion));
    }

    private Login start(long accountId, AccountRole role, String authVersion) {
        String sid = UUID.randomUUID().toString();
        String secret = tokenSecret();
        Long result = redis.execute(START, List.of(key(sid)), Long.toString(accountId), role.name(), hash(secret),
                activity(), Long.toString(IDLE_SECONDS), authVersion);
        if (!Long.valueOf(1).equals(result)) throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        return new Login(new AccountPrincipal(accountId, role, sid), sid + "." + secret, IDLE_SECONDS);
    }

    /** Redis에서 로그인 상태를 확인하고 사용자가 직접 요청한 경우에만 미활동 만료 시각을 연장한다. */
    public boolean isActive(AccountPrincipal principal, boolean activity) {
        Long version = currentVersion(principal.accountId(), principal.role());
        return version != null && check(principal, activity, Long.toString(version));
    }

    /** 행 잠금 후 읽은 최신 버전으로 본인 변경 직전의 세션을 다시 확인한다. */
    public boolean matchesStaffVersion(AccountPrincipal principal, long version) {
        return principal.role() == AccountRole.STAFF && check(principal, false, Long.toString(version));
    }

    public boolean matchesOwnerVersion(AccountPrincipal principal, long version) {
        return principal.role() == AccountRole.OWNER && check(principal, false, Long.toString(version));
    }

    private Long currentVersion(long accountId, AccountRole role) {
        return role == AccountRole.STAFF ? staffAuthentication.currentVersion(accountId)
                : ownerAuthentication.currentVersion(accountId);
    }

    private boolean check(AccountPrincipal principal, boolean activity, String version) {
        Long result = redis.execute(CHECK, List.of(key(principal.sessionId())), Long.toString(principal.accountId()),
                principal.role().name(), Boolean.toString(activity), activity(), Long.toString(IDLE_SECONDS), version);
        return Long.valueOf(1).equals(result);
    }

    /** 미활동 시간을 연장하지 않으며, 한 번의 Redis 연산으로 갱신 토큰을 교체한다. */
    public Login rotate(String value) {
        String[] token = parse(value);
        String identity = redis.execute(REFRESH_IDENTITY, List.of(key(token[0])), hash(token[1]));
        if (identity == null) throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        String[] account = identity.split(":", -1);
        AccountPrincipal principal = new AccountPrincipal(Long.parseLong(account[0]), AccountRole.valueOf(account[1]), token[0]);
        String version = principal.role() == AccountRole.OWNER && account[2].isEmpty() ? "0" : account[2];
        Long current = currentVersion(principal.accountId(), principal.role());
        if (current == null || !Long.toString(current).equals(version)) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        String next = tokenSecret();
        String result = redis.execute(ROTATE, List.of(key(token[0])), hash(token[1]), hash(next), account[0], account[1], version);
        if (result == null) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        String[] fields = result.split(":");
        long maxAge = Math.max(0, Long.parseLong(fields[2]) / 1000);
        return new Login(principal, token[0] + "." + next, maxAge);
    }

    /** 인증을 통과한 액세스 토큰으로 식별한 로그인 상태를 무효화한다. */
    public void revoke(AccountPrincipal principal) {
        redis.delete(key(principal.sessionId()));
    }

    /** 쿠키의 값이 현재 갱신 토큰과 일치할 때만 로그인 상태를 무효화한다. */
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

    /** 컨트롤러가 로그인 정보와 갱신 토큰을 각각 응답 본문과 쿠키로 전달하는 데 필요한 값을 담는다. */
    public record Login(AccountPrincipal principal, String refreshCookie, long maxAgeSeconds) {}
}
