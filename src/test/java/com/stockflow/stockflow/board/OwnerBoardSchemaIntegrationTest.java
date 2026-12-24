package com.stockflow.stockflow.board;

import com.stockflow.stockflow.account.OwnerFixture;

import static org.assertj.core.api.Assertions.*;
import com.stockflow.stockflow._core.config.CommonSchema;
import java.sql.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.mock.env.MockEnvironment;

/** 신규 초기 스키마와 기존 DB 마이그레이션의 동일 제약 및 인덱스 기준을 확인한다. */
@EnabledIfEnvironmentVariable(named = "SCHEMA_TEST_DB_URL", matches = ".+")
class OwnerBoardSchemaIntegrationTest {
    private static final Resource CATEGORY_MIGRATION =
            new ClassPathResource("db/migration/V009__owner_post_category_collation.sql");

    static void checkCategories(JdbcTemplate jdbc, long ownerId) {
        String post = """
                INSERT INTO owner_post(owner_id,category,title,content,created_at,updated_at)
                VALUES (?,?,'제목','원문',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """;
        for (String category : new String[]{"QUESTION", "INFO", "FREE"}) {
            assertThat(jdbc.update(post, ownerId, category)).isOne();
        }
        for (String category : new String[]{"free", "Free", "Frée", "UNKNOWN"}) {
            assertThatThrownBy(() -> jdbc.update(post, ownerId, category))
                    .hasRootCauseMessage("Check constraint 'ck_owner_post_category' is violated.");
        }
    }

    @Test
    void appliesNewAndExistingSchemasAndChecksForeignKeysCategoryAndFinalIndexes() throws Exception {
        for (String scenario : new String[]{"fresh", "legacy", "invalid"}) {
            boolean legacy = !scenario.equals("fresh");
            String database = "stockflow_board_test_" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
            try (Connection connection = DriverManager.getConnection(System.getenv("SCHEMA_TEST_DB_URL"),
                    System.getenv("SCHEMA_TEST_DB_USERNAME"), System.getenv("SCHEMA_TEST_DB_PASSWORD"))) {
                String originalCatalog = connection.getCatalog();
                JdbcTemplate jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
                assertThat(jdbc.queryForObject("SELECT VERSION()", String.class)).startsWith("8.4.");
                jdbc.execute("CREATE DATABASE " + database + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                try {
                    connection.setCatalog(database);
                    String schema = new ClassPathResource("db/schema.sql").getContentAsString(StandardCharsets.UTF_8);
                    if (legacy) schema = schema.substring(0, schema.indexOf("CREATE TABLE owner_post ("));
                    ScriptUtils.executeSqlScript(connection, new ByteArrayResource(schema.getBytes(StandardCharsets.UTF_8)));
                    jdbc.update("INSERT INTO owner(id, email, signup_method, password_hash, display_name, created_at, updated_at) VALUES (?, 'schema@example.test','EMAIL','hash','스키마 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", OwnerFixture.nextId(jdbc));
                    if (legacy) {
                        ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V007__owner_board.sql"));
                        jdbc.update("""
                                INSERT INTO owner_post(id,owner_id,category,title,content,created_at,updated_at)
                                VALUES (1,1,'FREE','기존 글','기존 원문',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                                """);
                        ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V008__owner_post_indexes.sql"));
                        if (scenario.equals("invalid")) {
                            jdbc.update("UPDATE owner_post SET category = 'free' WHERE id = 1");
                            assertThatThrownBy(() -> ScriptUtils.executeSqlScript(connection, CATEGORY_MIGRATION))
                                    .hasRootCauseMessage("Check constraint 'ck_owner_post_category' is violated.");
                            assertThat(jdbc.queryForObject("SELECT category FROM owner_post WHERE id = 1", String.class))
                                    .isEqualTo("free");
                            continue;
                        }
                        ScriptUtils.executeSqlScript(connection, CATEGORY_MIGRATION);
                        assertThat(jdbc.queryForObject("SELECT content FROM owner_post WHERE id=1", String.class))
                                .isEqualTo("기존 원문");
                    }
                    if (legacy) {
                        ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V010__handover_board.sql"));
                        ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V012__handover_delete_actor.sql"));
                    }
                    MockEnvironment env = new MockEnvironment();
                    env.setActiveProfiles("ci");
                    new CommonSchema(jdbc, env).afterPropertiesSet();
                    // 재기동 시 이미 적용된 CHECK도 같은 정의로 인식한다.
                    new CommonSchema(jdbc, env).afterPropertiesSet();
                    assertThat(jdbc.queryForObject("SELECT display_name FROM owner WHERE id = 1", String.class)).isEqualTo("스키마 점주");
                    assertThat(jdbc.queryForObject("""
                            SELECT collation_name FROM information_schema.columns
                            WHERE table_schema = DATABASE() AND table_name = 'owner_post' AND column_name = 'category'
                            """, String.class)).isEqualTo("utf8mb4_0900_bin");
                    checkCategories(jdbc, 1);
                    assertThatThrownBy(() -> jdbc.update("INSERT INTO owner_post(owner_id,category,title,content,created_at,updated_at) VALUES (999,'FREE','제목','원문',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))"))
                            .isInstanceOf(DataIntegrityViolationException.class);
                    String comment = "INSERT INTO owner_post_comment(owner_post_id,owner_id,content,created_at,updated_at) VALUES (?,?,'원문',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))";
                    jdbc.update(comment, 1, 1);
                    assertThatThrownBy(() -> jdbc.update(comment, 999, 1)).isInstanceOf(DataIntegrityViolationException.class);
                    assertThatThrownBy(() -> jdbc.update(comment, 1, 999)).isInstanceOf(DataIntegrityViolationException.class);
                    assertThatThrownBy(() -> jdbc.update("DELETE FROM owner_post WHERE id=1")).isInstanceOf(DataIntegrityViolationException.class);
                    String recordOwnerTable = legacy ? "owner" : "owner_identity";
                    assertThatThrownBy(() -> jdbc.update("DELETE FROM " + recordOwnerTable + " WHERE id=1"))
                            .isInstanceOf(DataIntegrityViolationException.class);
                    assertThat(jdbc.queryForList("""
                        SELECT CONCAT(index_name, ':', GROUP_CONCAT(column_name ORDER BY seq_in_index))
                        FROM information_schema.statistics
                        WHERE table_schema = DATABASE() AND table_name = 'owner_post' GROUP BY index_name
                        """, String.class)).containsExactlyInAnyOrder("PRIMARY:id", "fk_owner_post_owner_id:owner_id",
                                "brd1:deleted_at,created_at,id", "brd2:owner_id,deleted_at,created_at,id", "brd3:deleted_at,title");
                    assertThat(jdbc.queryForList("""
                        SELECT column_name FROM information_schema.statistics
                        WHERE table_schema = DATABASE() AND table_name = 'owner_post_comment' ORDER BY column_name
                        """, String.class)).containsExactly("id", "owner_id", "owner_post_id");
                    assertThat(jdbc.queryForObject("""
                        SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE()
                        AND table_name IN ('owner_post','owner_post_comment') AND column_name IN ('created_at','updated_at','deleted_at')
                        AND datetime_precision = 6
                        """, Long.class)).isEqualTo(6);
                } finally {
                    connection.setCatalog(originalCatalog);
                    jdbc.execute("DROP DATABASE " + database);
                }
            }
        }
    }
}

