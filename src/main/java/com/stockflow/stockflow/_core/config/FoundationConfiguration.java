package com.stockflow.stockflow._core.config;

import java.net.URI;
import java.time.Clock;
import java.util.Set;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/** 인증에서 공유하는 시계와 비밀번호 인코더를 구성한다. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AuthSettings.class)
public class FoundationConfiguration {
    /** Prevents the disposable schema profiles from reaching a shared server. */
    @Bean
    static BeanFactoryPostProcessor protectDisposableSchema(Environment environment) {
        return factory -> {
            if (!environment.matchesProfiles("local", "ci")) {
                return;
            }
            String jdbcUrl = environment.getRequiredProperty("spring.datasource.url");
            if (!jdbcUrl.startsWith("jdbc:mysql://")) {
                throw new IllegalStateException("Use a loopback MySQL URL with the disposable profiles");
            }
            URI server = URI.create(jdbcUrl.substring("jdbc:".length()));
            if (server.getHost() == null || !Set.of("localhost", "127.0.0.1", "[::1]").contains(server.getHost())) {
                throw new IllegalStateException("Use a loopback MySQL URL with the disposable profiles");
            }
        };
    }
    @Bean
    Clock utcClock() {
        return Clock.systemUTC();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
