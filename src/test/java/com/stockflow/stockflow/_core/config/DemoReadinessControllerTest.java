package com.stockflow.stockflow._core.config;


import org.springframework.http.ResponseEntity;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DemoReadinessControllerTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final DemoReadinessController controller = new DemoReadinessController(jdbc, redis);

    @Test
    void bothConnectionsMustRespond() {
        when(jdbc.queryForObject("SELECT 1", Integer.class)).thenReturn(1);
        RedisConnection connection = mock(RedisConnection.class);
        when(connection.ping()).thenReturn("PONG", "unexpected");
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisCallback<String>>any()))
                .thenAnswer(call -> call.<RedisCallback<String>>getArgument(0).doInRedis(connection));
        assertEquals(204, controller.ready().getStatusCode().value());
        assertEquals(503, controller.ready().getStatusCode().value());
    }

    @Test
    void databaseFailureBlocksReadiness() {
        when(jdbc.queryForObject("SELECT 1", Integer.class)).thenThrow(new IllegalStateException());
        assertEquals(503, controller.ready().getStatusCode().value());
        verifyNoInteractions(redis);
    }

    @Test
    void redisFailureReturnsNoDetails() {
        when(jdbc.queryForObject("SELECT 1", Integer.class)).thenReturn(1);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisCallback<String>>any()))
                .thenThrow(new IllegalStateException("connection unavailable"));
        ResponseEntity<Void> response = controller.ready();
        assertEquals(503, response.getStatusCode().value());
        assertNull(response.getBody());
    }
}
