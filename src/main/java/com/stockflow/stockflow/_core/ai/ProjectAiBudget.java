package com.stockflow.stockflow._core.ai;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

/** 최근 60초와 태평양 업무일의 프로젝트·기능 예산을 한 Lua 실행으로 예약한다. */
public final class ProjectAiBudget {
    public enum Feature { TRANSLATION, RECOMMENDATION }
    public record Reservation(String minuteKey, String id, long dayStart, long dayEnd) {}
    static final ZoneId PACIFIC = ZoneId.of("America/Los_Angeles");
    record DayWindow(String date, long start, long end) {}

    static DayWindow dayWindow(Instant now) {
        var day = now.atZone(PACIFIC).toLocalDate();
        return new DayWindow(day.toString(), day.atStartOfDay(PACIFIC).toInstant().toEpochMilli(),
                day.plusDays(1).atStartOfDay(PACIFIC).toInstant().toEpochMilli());
    }
    private static final DefaultRedisScript<Long> TIME = new DefaultRedisScript<>(
            "local t=redis.call('TIME'); return t[1]*1000+math.floor(t[2]/1000)", Long.class);
    private static final DefaultRedisScript<Long> RESERVE = new DefaultRedisScript<>("""
            local t=redis.call('TIME')
            local now=t[1]*1000+math.floor(t[2]/1000)
            if now < tonumber(ARGV[1]) or now >= tonumber(ARGV[2]) then return 0 end
            local count,tokens,fc,ft=0,0,0,0
            local rows=redis.call('HGETALL',KEYS[1])
            for i=1,#rows,2 do
              local entry=cjson.decode(rows[i+1])
              if entry[1] <= now-60000 then
                redis.call('HDEL',KEYS[1],rows[i])
              else
                count=count+1; tokens=tokens+entry[3]
                if entry[2] == ARGV[3] then fc=fc+1; ft=ft+entry[3] end
              end
            end
            local daily=tonumber(redis.call('HGET',KEYS[2],'project') or '0')
            local fd=tonumber(redis.call('HGET',KEYS[2],ARGV[3]) or '0')
            local input=tonumber(ARGV[5])
            if count+1 > tonumber(ARGV[6]) or daily+1 > tonumber(ARGV[7])
              or tokens+input > tonumber(ARGV[8]) or fc+1 > tonumber(ARGV[9])
              or fd+1 > tonumber(ARGV[10]) or ft+input > tonumber(ARGV[11]) then return 0 end
            redis.call('HSET',KEYS[1],ARGV[4],cjson.encode({now,ARGV[3],input,0}))
            redis.call('PEXPIRE',KEYS[1],120000)
            redis.call('HINCRBY',KEYS[2],'project',1)
            redis.call('HINCRBY',KEYS[2],ARGV[3],1)
            redis.call('PEXPIREAT',KEYS[2],ARGV[2])
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> SETTLE = new DefaultRedisScript<>("""
            local raw=redis.call('HGET',KEYS[1],ARGV[1])
            if not raw then return 0 end
            local entry=cjson.decode(raw)
            if entry[4] == 1 then return 0 end
            entry[3]=tonumber(ARGV[2]); entry[4]=1
            redis.call('HSET',KEYS[1],ARGV[1],cjson.encode(entry))
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> CONFIRM = new DefaultRedisScript<>("""
            local t=redis.call('TIME')
            local now=t[1]*1000+math.floor(t[2]/1000)
            if now < tonumber(ARGV[2]) or now >= tonumber(ARGV[3]) then return 0 end
            local raw=redis.call('HGET',KEYS[1],ARGV[1])
            if not raw then return 0 end
            local entry=cjson.decode(raw)
            if entry[1] <= now-60000 then return 0 end
            entry[1]=now
            redis.call('HSET',KEYS[1],ARGV[1],cjson.encode(entry))
            redis.call('PEXPIRE',KEYS[1],120000)
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;
    private final AiBudgetProperties limits;
    private final String prefix;

    public ProjectAiBudget(StringRedisTemplate redis, AiBudgetProperties limits) {
        this.redis = redis;
        this.limits = limits;
        // 키가 달라도 프로젝트가 같으면 한도를 공유한다. Redis Cluster에서도 같은 슬롯이다.
        this.prefix = "stockflow:ai:{" + limits.projectId() + "}:";
    }

    public Reservation reserve(Feature feature, long inputUpperBound) {
        if (feature == null || inputUpperBound <= 0) throw new AiBudgetDenied();
        try {
            Long millis = redis.execute(TIME, List.of());
            if (millis == null) throw new AiBudgetDenied();
            var day = dayWindow(Instant.ofEpochMilli(millis));
            boolean translation = feature == Feature.TRANSLATION;
            String id = UUID.randomUUID().toString();
            String key = prefix + "minute";
            Long reserved = redis.execute(RESERVE, List.of(key, prefix + "day:" + day.date()),
                    Long.toString(day.start()), Long.toString(day.end()), feature.name(), id,
                    Long.toString(inputUpperBound), Integer.toString(limits.projectRpm()),
                    Integer.toString(limits.projectRpd()), Integer.toString(limits.projectInputTpm()),
                    Integer.toString(translation ? limits.translationRpm() : limits.recommendationRpm()),
                    Integer.toString(translation ? limits.translationRpd() : limits.recommendationRpd()),
                    Integer.toString(translation ? limits.translationInputTpm() : limits.recommendationInputTpm()));
            if (!Long.valueOf(1).equals(reserved)) throw new AiBudgetDenied();
            return new Reservation(key, id, day.start(), day.end());
        } catch (AiBudgetDenied denied) {
            throw denied;
        } catch (RuntimeException unavailable) {
            // Redis의 주소·인증 정보나 원인 메시지를 예외 체인에 싣지 않는다.
            throw new AiBudgetDenied();
        }
    }

    /** 연결 중 분 경계·태평양 자정을 넘었거나 Redis 확인이 불가능하면 전송하지 않는다. */
    public void confirm(Reservation reservation) {
        try {
            Long result=redis.execute(CONFIRM,List.of(reservation.minuteKey()),reservation.id(),
                    Long.toString(reservation.dayStart()),Long.toString(reservation.dayEnd()));
            if (!Long.valueOf(1).equals(result)) throw new AiBudgetDenied();
        } catch (RuntimeException unavailable) {
            throw new AiBudgetDenied();
        }
    }

    /** 미확인·실패 호출은 예약량을 유지한다. 호출 횟수는 정산으로 반환하지 않는다. */
    public void settle(Reservation reservation, Long actualInputTokens) {
        if (actualInputTokens == null || actualInputTokens <= 0) return;
        try {
            redis.execute(SETTLE, List.of(reservation.minuteKey()), reservation.id(), actualInputTokens.toString());
        } catch (RuntimeException unavailable) {
            // 예약은 이미 Redis에 남아 있으므로 정산 실패가 추가 호출 여유를 만들지 않는다.
        }
    }
}
