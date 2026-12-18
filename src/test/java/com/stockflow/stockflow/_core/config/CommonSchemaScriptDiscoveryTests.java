package com.stockflow.stockflow._core.config;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;

/** SQL 파일명과 버전 충돌을 데이터베이스 연결 전에 검증한다. */
class CommonSchemaScriptDiscoveryTests {
    @TempDir Path fixtures;

    @Test
    void rejectsDuplicateNumericVersionsBeforeConnecting() throws Exception {
        rejectsFixture("V0001__duplicate.sql", "SELECT 1;", "Duplicate common schema version 1");
    }

    @Test
    void rejectsInvalidScriptFilenamesBeforeConnecting() throws Exception {
        rejectsFixture("constraints.sql", "SELECT 1;", "Invalid common schema SQL filename: constraints.sql");
    }

    @Test
    void rejectsEmptyVersionsBeforeConnecting() throws Exception {
        rejectsFixture("V002__empty.sql", " \n", "Empty common schema SQL: V002__empty.sql");
    }

    private void rejectsFixture(String filename, String contents, String message) throws Exception {
        Path directory = Files.createDirectories(fixtures.resolve("db/constraints"));
        Files.writeString(directory.resolve(filename), contents);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        Thread thread = Thread.currentThread();
        ClassLoader parent = thread.getContextClassLoader();
        try (URLClassLoader loader = new URLClassLoader(new URL[]{fixtures.toUri().toURL()}, parent)) {
            thread.setContextClassLoader(loader);
            assertThatThrownBy(new CommonSchema(jdbc, new MockEnvironment())::afterPropertiesSet)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(message);
            verifyNoInteractions(jdbc);
        } finally {
            thread.setContextClassLoader(parent);
        }
    }
}
