package com.stockflow.stockflow._core.ai;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.json.JsonMapper;

/** AI를 활성화한 서버에서만 공유 예산과 전송기를 구성한다. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "stockflow.ai", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(AiBudgetProperties.class)
public class AiBudgetConfiguration {
    @Bean
    ProjectAiBudget projectAiBudget(StringRedisTemplate redis, AiBudgetProperties properties) {
        return new ProjectAiBudget(redis, properties);
    }

    @Bean(destroyMethod = "close")
    AiBudgetHttpTransport aiBudgetHttpTransport(ProjectAiBudget budget,
            @Value("${stockflow.ai.timeout}") Duration timeout) {
        if (timeout.isZero() || timeout.isNegative()) {
            throw new IllegalStateException("AI_TIMEOUT은 0보다 커야 합니다.");
        }
        return new AiBudgetHttpTransport(budget, JsonMapper.builder().build(), timeout);
    }
}
