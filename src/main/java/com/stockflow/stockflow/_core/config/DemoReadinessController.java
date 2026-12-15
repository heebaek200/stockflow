package com.stockflow.stockflow._core.config;

import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 공개 API 프록시 경로 밖에서 배포 대상의 실제 DB와 세션 저장소 연결을 확인한다. */
@Profile("demo")
@RestController
public class DemoReadinessController {
    private final JdbcTemplate jdbc;
    private final StringRedisTemplate redis;

    /** 백엔드가 업무 요청에 사용하는 두 연결을 그대로 사용한다. */
    public DemoReadinessController(JdbcTemplate jdbc, StringRedisTemplate redis) {
        this.jdbc = jdbc;
        this.redis = redis;
    }

    /** 두 저장소가 모두 응답하면 204, 그 외에는 연결 정보 없이 503을 반환한다. */
    @GetMapping("/internal/deploy/ready")
    public ResponseEntity<Void> ready() {
        try {
            if (Integer.valueOf(1).equals(jdbc.queryForObject("SELECT 1", Integer.class))
                    && "PONG".equals(redis.execute((RedisCallback<String>) connection -> connection.ping()))) {
                return ResponseEntity.noContent().build();
            }
        } catch (RuntimeException unavailable) {
            // 배포 스크립트는 HTTP 상태로만 재시도를 결정한다.
        }
        return ResponseEntity.status(503).build();
    }
}
