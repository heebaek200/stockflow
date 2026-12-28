package com.stockflow.stockflow._core.ai;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

/** 실제 공급자 없이 초기화 경계와 Redis 장애 시 차단을 확인한다. */
class ProjectAiBudgetTest {
    static AiBudgetProperties limits(String id) {
        return new AiBudgetProperties(id,15,500,250000,10,400,200000,5,100,50000);
    }

    @Test
    void pacificMidnightAndDaylightSavingUseCalendarDays() {
        assertThat(ProjectAiBudget.dayWindow(Instant.parse("2026-12-28T07:59:59Z")).date())
                .isEqualTo("2026-12-27");
        assertThat(ProjectAiBudget.dayWindow(Instant.parse("2026-12-28T08:00:00Z")).date())
                .isEqualTo("2026-12-28");
        for (var sample : List.of("2026-03-08T12:00:00Z", "2026-11-01T12:00:00Z")) {
            var day=ProjectAiBudget.dayWindow(Instant.parse(sample));
            assertThat(Duration.ofMillis(day.end()-day.start()).toHours())
                    .isEqualTo(sample.contains("03-08") ? 23 : 25);
        }
    }

    @Test
    void redisFailureIsSanitizedAndRejectsBeforeSending() {
        var redis=mock(StringRedisTemplate.class);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList()))
                .thenThrow(new IllegalStateException("PRIVATE_REDIS_AUTH"));
        var budget=new ProjectAiBudget(redis,limits("test"));
        assertThatThrownBy(() -> budget.reserve(ProjectAiBudget.Feature.RECOMMENDATION,100))
                .isInstanceOf(AiBudgetDenied.class).hasNoCause().hasMessageNotContaining("PRIVATE_REDIS_AUTH");
    }
}
