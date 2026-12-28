package com.stockflow.stockflow._core.ai;

import static org.assertj.core.api.Assertions.*;
import static com.stockflow.stockflow._core.ai.ProjectAiBudget.Feature.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

/** 전용 Redis와 고유 프로젝트 키만 사용하며 다른 데이터는 조회·삭제하지 않는다. */
@EnabledIfEnvironmentVariable(named="AI_BUDGET_TEST_REDIS_PORT", matches="[0-9]+")
class ProjectAiBudgetRedisTest {
    private LettuceConnectionFactory connection;
    private StringRedisTemplate redis;
    private ProjectAiBudget serverA;
    private ProjectAiBudget serverB;
    private String prefix;
    private String daily;

    @BeforeEach
    void connect() {
        connection=new LettuceConnectionFactory("127.0.0.1",
                Integer.parseInt(System.getenv("AI_BUDGET_TEST_REDIS_PORT")));
        connection.afterPropertiesSet();
        redis=new StringRedisTemplate(connection);
        String project="budget-test-"+UUID.randomUUID();
        prefix="stockflow:ai:{"+project+"}:";
        daily=prefix+"day:"+ProjectAiBudget.dayWindow(Instant.now()).date();
        serverA=new ProjectAiBudget(redis,ProjectAiBudgetTest.limits(project));
        serverB=new ProjectAiBudget(redis,ProjectAiBudgetTest.limits(project));
    }

    @AfterEach
    void close() {
        if(redis!=null) {
            redis.delete(List.of(prefix+"minute",daily,prefix+"day:2000-01-01"));
        }
        if(connection!=null) connection.destroy();
    }

    @Test
    void twoServersShareAtomicProjectAndFeatureBudgets() throws Exception {
        try(var pool=Executors.newFixedThreadPool(12)) {
            var work=new ArrayList<java.util.concurrent.Future<Boolean>>();
            for(int i=0;i<60;i++) {
                int index=i;
                work.add(pool.submit(() -> {
                    try {
                        (index%2==0 ? serverA : serverB).reserve(index%3==0 ? RECOMMENDATION : TRANSLATION,1);
                        return true;
                    } catch(AiBudgetDenied denied) { return false; }
                }));
            }
            int accepted=0;
            for(var result:work) if(result.get(10,TimeUnit.SECONDS)) accepted++;
            assertThat(accepted).isEqualTo(15);
        }
        assertThat(redis.opsForHash().get(daily,"project")).isEqualTo("15");
        assertThat(redis.opsForHash().get(daily,"TRANSLATION")).isEqualTo("10");
        assertThat(redis.opsForHash().get(daily,"RECOMMENDATION")).isEqualTo("5");
    }

    @ParameterizedTest
    @ValueSource(strings={"project-rpm","project-rpd","project-tpm","feature-rpm","feature-rpd","feature-tpm",
            "recommendation-rpd","recommendation-tpm"})
    void rejectsEachExceededLimitWithoutPartialReservation(String limit) {
        switch(limit) {
            case "project-rpm" -> { for(int i=0;i<15;i++) entry("old"+i,"OTHER",1,0); }
            case "project-rpd" -> redis.opsForHash().put(daily,"project","500");
            case "project-tpm" -> entry("old","OTHER",250000,0);
            case "feature-rpm" -> { for(int i=0;i<10;i++) entry("old"+i,"TRANSLATION",1,0); }
            case "feature-rpd" -> redis.opsForHash().put(daily,"TRANSLATION","400");
            case "feature-tpm" -> entry("old","TRANSLATION",200000,0);
            case "recommendation-rpd" -> redis.opsForHash().put(daily,"RECOMMENDATION","100");
            case "recommendation-tpm" -> entry("old","RECOMMENDATION",50000,0);
            default -> throw new AssertionError(limit);
        }
        var before=redis.opsForHash().entries(daily);
        assertThatThrownBy(() -> serverA.reserve(limit.startsWith("recommendation") ? RECOMMENDATION : TRANSLATION,1))
                .isInstanceOf(AiBudgetDenied.class);
        assertThat(redis.opsForHash().entries(daily)).isEqualTo(before);
    }

    @Test
    void confirmsAtSendTimeAndRejectsExpiredOrPreviousDayReservations() {
        var reservation=serverA.reserve(TRANSLATION,100);
        serverB.confirm(reservation);
        assertThat(redis.opsForHash().get(daily,"project")).isEqualTo("1");
        var previousDay=new ProjectAiBudget.Reservation(reservation.minuteKey(),reservation.id(),0,1);
        assertThatThrownBy(() -> serverB.confirm(previousDay)).isInstanceOf(AiBudgetDenied.class);
        entry(reservation.id(),"TRANSLATION",100,61000);
        assertThatThrownBy(() -> serverB.confirm(reservation)).isInstanceOf(AiBudgetDenied.class);
        assertThat(redis.opsForHash().get(daily,"project")).isEqualTo("1");
    }

    @Test
    void settlementReleasesOnlyKnownTokensOnceAndNeverReturnsRequestCounts() {
        var reservation=serverA.reserve(TRANSLATION,200000);
        serverA.settle(reservation,null);
        assertThatThrownBy(() -> serverB.reserve(TRANSLATION,1)).isInstanceOf(AiBudgetDenied.class);
        serverB.settle(reservation,100L);
        serverA.settle(reservation,1L);
        assertThat(redis.opsForHash().get(prefix+"minute",reservation.id()).toString()).contains(",100,1]");
        serverB.reserve(TRANSLATION,199900);
        assertThat(redis.opsForHash().get(daily,"project")).isEqualTo("2");
        assertThatThrownBy(() -> serverA.reserve(TRANSLATION,1)).isInstanceOf(AiBudgetDenied.class);
    }

    @Test
    void failedAttemptsConsumeDailyCapacityAndLeaveRecommendationShare() {
        redis.opsForHash().put(daily,"project","399");
        redis.opsForHash().put(daily,"TRANSLATION","399");
        // 실패·재시도는 각각 reserve를 거치고 정산하지 않아도 호출량이 유지된다.
        serverA.reserve(TRANSLATION,100);
        assertThatThrownBy(() -> serverB.reserve(TRANSLATION,100)).isInstanceOf(AiBudgetDenied.class);
        serverB.reserve(RECOMMENDATION,100);
        assertThat(redis.opsForHash().get(daily,"project")).isEqualTo("401");
        assertThat(redis.opsForHash().get(daily,"TRANSLATION")).isEqualTo("400");
        assertThat(redis.opsForHash().get(daily,"RECOMMENDATION")).isEqualTo("1");
        assertThat(redis.getExpire(daily,TimeUnit.MILLISECONDS)).isPositive().isLessThanOrEqualTo(
                ProjectAiBudget.dayWindow(Instant.now()).end()-System.currentTimeMillis()+1000);
    }

    @Test
    void expiresRollingMinuteEntriesWithoutResettingDailyCounts() {
        for(int i=0;i<10;i++) entry("expired"+i,"TRANSLATION",20000,61000);
        redis.opsForHash().put(daily,"project","10");
        redis.opsForHash().put(daily,"TRANSLATION","10");
        serverB.reserve(TRANSLATION,100);
        assertThat(redis.opsForHash().size(prefix+"minute")).isOne();
        assertThat(redis.opsForHash().get(daily,"project")).isEqualTo("11");
        // 전날 카운터가 남아 있어도 오늘 카운터와 섞이지 않는다.
        redis.opsForHash().put(prefix+"day:2000-01-01","project","500");
        serverA.reserve(RECOMMENDATION,100);
        assertThat(redis.opsForHash().get(daily,"project")).isEqualTo("12");
    }

    private void entry(String id,String feature,int tokens,long age) {
        redis.opsForHash().put(prefix+"minute",id,"["+(System.currentTimeMillis()-age)+",\""+feature+"\","+tokens+",0]");
    }
}
