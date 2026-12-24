package com.stockflow.stockflow.account.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import java.util.List;

/** 점주가 로그인한 상태에서 비밀번호 변경과 탈퇴에 사용하는 확인 횟수를 공유한다. */
@Component
class OwnerPasswordAttempts {
    private static final int LIMIT = 5;
    private static final int WINDOW_SECONDS = 15 * 60;
    private static final DefaultRedisScript<Long> RECORD_FAILURE = new DefaultRedisScript<>("""
            local failures = redis.call('INCR', KEYS[1])
            if failures == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end
            return failures
            """, Long.class);

    private final StringRedisTemplate redis;

    OwnerPasswordAttempts(StringRedisTemplate redis) {
        this.redis = redis;
    }

    void requireAvailable(String accountUuid) {
        String failures = redis.opsForValue().get(key(accountUuid));
        if (failures != null && Long.parseLong(failures) >= LIMIT) throw blocked();
    }

    void reject(String accountUuid) {
        long failures = redis.execute(RECORD_FAILURE, List.of(key(accountUuid)), Integer.toString(WINDOW_SECONDS));
        throw failures >= LIMIT ? blocked() : new BusinessException(ErrorCode.CURRENT_PASSWORD_INVALID);
    }

    void clear(String accountUuid) {
        redis.delete(key(accountUuid));
    }

    private static String key(String accountUuid) {
        return "auth:owner:password-attempts:" + accountUuid;
    }

    private static BusinessException blocked() {
        return new BusinessException(ErrorCode.OWNER_PASSWORD_ATTEMPTS_EXCEEDED);
    }
}
