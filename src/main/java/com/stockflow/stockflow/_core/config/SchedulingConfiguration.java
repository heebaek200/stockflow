package com.stockflow.stockflow._core.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;

/** CI 통합 테스트와 예약 작업의 자동 실행을 분리한다. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@Profile("!ci")
public class SchedulingConfiguration {
}