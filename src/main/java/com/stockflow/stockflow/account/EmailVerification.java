package com.stockflow.stockflow.account;

import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

/** Owns challenge delivery, limited confirmation attempts and signup proof consumption. */
@Service
public class EmailVerification {
    private static final Pattern IDENTIFIER = Pattern.compile("[a-f0-9]{64}\\.[a-f0-9-]{36}");
    private static final DefaultRedisScript<Long> SEND = script("""
            local cooldown = redis.call('TTL', KEYS[2])
            if cooldown >= 0 then return math.max(1, cooldown) end
            redis.call('SET', KEYS[2], ARGV[1], 'EX', 60)
            redis.call('HSET', KEYS[1], 'id', ARGV[1], 'email', ARGV[2],
                       'code', ARGV[3], 'attempts', 5)
            redis.call('EXPIRE', KEYS[1], 300)
            return 0
            """);
    private static final DefaultRedisScript<Long> CONFIRM = script("""
            if redis.call('HGET', KEYS[1], 'id') ~= ARGV[1] then return 0 end
            if redis.call('HGET', KEYS[1], 'code') ~= ARGV[2] then
                if redis.call('HINCRBY', KEYS[1], 'attempts', -1) <= 0 then
                    redis.call('DEL', KEYS[1])
                end
                return 0
            end
            redis.call('HSET', KEYS[2], 'email', redis.call('HGET', KEYS[1], 'email'))
            redis.call('EXPIRE', KEYS[2], 600)
            redis.call('DEL', KEYS[1])
            return 1
            """);
    private static final DefaultRedisScript<Long> CANCEL_SEND = script("""
            if redis.call('HGET', KEYS[1], 'id') == ARGV[1] then redis.call('DEL', KEYS[1]) end
            if redis.call('GET', KEYS[2]) == ARGV[1] then redis.call('DEL', KEYS[2]) end
            return 1
            """);
    private static final DefaultRedisScript<Long> RESERVE = script("""
            if redis.call('HGET', KEYS[1], 'email') ~= ARGV[1] then return 0 end
            return redis.call('HSETNX', KEYS[1], 'reservation', ARGV[2])
            """);
    private static final DefaultRedisScript<Long> FINISH = script("""
            if redis.call('HGET', KEYS[1], 'reservation') ~= ARGV[1] then return 0 end
            if ARGV[2] == 'true' then return redis.call('DEL', KEYS[1]) end
            return redis.call('HDEL', KEYS[1], 'reservation')
            """);
    private final StringRedisTemplate redis;
    private final VerificationMail mail;
    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    public EmailVerification(StringRedisTemplate redis, VerificationMail mail, AuthSettings settings) {
        this.redis = redis;
        this.mail = mail;
        key = AuthSettings.hmacKey(settings.verificationKey());
    }

    /** Issues a challenge only if the normalized address has passed the resend cooldown. */
    public String send(String rawEmail) {
        String email = normalize(rawEmail);
        String group = digest("email:" + email);
        String verification = group + "." + UUID.randomUUID();
        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        List<String> keys = List.of(prefix(group) + ":challenge", prefix(group) + ":cooldown");
        Long retry = redis.execute(SEND, keys, verification, email, digest("code:" + verification + ":" + code));
        if (retry == null) {
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
        if (retry > 0) {
            throw new BusinessException(ErrorCode.EMAIL_VERIFICATION_COOLDOWN, retry);
        }
        try {
            mail.send(email, code);
        } catch (RuntimeException error) {
            redis.execute(CANCEL_SEND, keys, verification);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
        return verification;
    }

    /** Exchanges a valid challenge for one proof in a single Redis operation. */
    public String confirm(String verification, String code) {
        String group = group(verification);
        String proof = group + "." + UUID.randomUUID();
        Long valid = redis.execute(CONFIRM, List.of(prefix(group) + ":challenge", proofKey(proof)), verification,
                digest("code:" + verification + ":" + code));
        requireValid(valid);
        return proof;
    }

    /** Assigns a proof to one request before the database transaction starts. */
    public Reservation reserve(String proof, String email) {
        String lock = UUID.randomUUID().toString();
        String redisKey = proofKey(proof);
        requireValid(redis.execute(RESERVE, List.of(redisKey), normalize(email), lock));
        return new Reservation(redisKey, lock);
    }

    /** Consumes a committed proof or releases it when a rollback is known. */
    public void finish(Reservation reservation, boolean committed) {
        redis.execute(FINISH, List.of(reservation.key()), reservation.lock(), Boolean.toString(committed));
    }

    static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private static void requireValid(Long result) {
        if (!Long.valueOf(1).equals(result)) {
            throw new BusinessException(ErrorCode.EMAIL_VERIFICATION_INVALID);
        }
    }

    private static DefaultRedisScript<Long> script(String source) {
        return new DefaultRedisScript<>(source, Long.class);
    }

    private static String proofKey(String proof) {
        return prefix(group(proof)) + ":proof:" + proof.substring(65);
    }

    private static String prefix(String group) {
        return "stockflow:verify:{" + group + "}";
    }

    private static String group(String token) {
        if (token == null || !IDENTIFIER.matcher(token).matches()) {
            throw new BusinessException(ErrorCode.EMAIL_VERIFICATION_INVALID);
        }
        return token.substring(0, 64);
    }

    private String digest(String input) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(input.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Email verification digest unavailable", error);
        }
    }

    /** Identifies the single request that reserved a proof. */
    public record Reservation(String key, String lock) {}
}
