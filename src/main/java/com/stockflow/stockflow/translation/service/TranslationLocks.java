package com.stockflow.stockflow.translation.service;

import com.stockflow.stockflow.translation.config.TranslationSettings;
import com.stockflow.stockflow.translation.dto.TranslationKey;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import java.util.List;

/** 공유 Redis는 중복 전송을 제어하고 최종 저장 권한은 MySQL 임대·세대로 판정한다. */
@Component
public class TranslationLocks {
    private static final DefaultRedisScript<Long> RELEASE=new DefaultRedisScript<>("if redis.call('GET',KEYS[1])==ARGV[1] then return redis.call('DEL',KEYS[1]) else return 0 end",Long.class);
    private final StringRedisTemplate redis;
    private final TranslationSettings settings;
    public TranslationLocks(StringRedisTemplate redis,TranslationSettings settings) { this.redis=redis; this.settings=settings; }
    public boolean acquire(TranslationKey key,String owner) { return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key(key),owner,settings.leaseDuration())); }
    public boolean owns(TranslationKey key,String owner) { return owner.equals(redis.opsForValue().get(key(key))); }
    public void release(TranslationKey key,String owner) {
        try { redis.execute(RELEASE,List.of(key(key)),owner); } catch(RuntimeException unavailable) { /* 임대 만료로 해제하며 다른 소유자의 잠금을 지우지 않는다. */ }
    }
    private String key(TranslationKey key) {
        return "stockflow:translation:{"+settings.projectId()+"}:"+TranslationApproval.fingerprint(
                key.type()+":"+key.resourceId()+":"+key.field()+":"+key.sourceVersion()+":"+key.language()+":"+key.policyVersion());
    }
}
