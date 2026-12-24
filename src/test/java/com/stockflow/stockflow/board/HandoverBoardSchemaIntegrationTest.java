package com.stockflow.stockflow.board;

import com.stockflow.stockflow.account.OwnerFixture;


import static org.assertj.core.api.Assertions.*;
import com.stockflow.stockflow._core.config.CommonSchema;
import java.util.Map;
import java.sql.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.core.io.ClassPathResource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.mock.env.MockEnvironment;

/** 신규·기존 DB의 작성자 FK 배타 제약과 말머리, 이력 체크섬 및 원문 보존을 검증한다. */
@EnabledIfEnvironmentVariable(named = "SCHEMA_TEST_DB_URL", matches = ".+")
class HandoverBoardSchemaIntegrationTest {
    @Test
    void appliesFreshAndLegacySchemasWithoutChangingExistingChecksums() throws Exception {
        for (boolean legacy : new boolean[]{false, true}) {
            String database = "stockflow_handover_" + UUID.randomUUID().toString().replace("-", "").substring(0,20);
            try (Connection connection = DriverManager.getConnection(System.getenv("SCHEMA_TEST_DB_URL"),
                    System.getenv("SCHEMA_TEST_DB_USERNAME"), System.getenv("SCHEMA_TEST_DB_PASSWORD"))) {
                String original = connection.getCatalog();
                JdbcTemplate jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
                jdbc.execute("CREATE DATABASE "+database+" CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                try {
                    connection.setCatalog(database);
                    String schema = new ClassPathResource("db/schema.sql").getContentAsString(StandardCharsets.UTF_8);
                    if (legacy) schema = schema.substring(0, schema.indexOf("-- 기존 데이터와 마이그레이션"));
                    ScriptUtils.executeSqlScript(connection, new ByteArrayResource(schema.getBytes(StandardCharsets.UTF_8)));
                    MockEnvironment env = new MockEnvironment(); env.setActiveProfiles("ci");
                    Map<Integer,String> existingHistory = new java.util.LinkedHashMap<>();
                    if (legacy) {
                        // 이전 버전만 적용한 실제 이력을 기록한 뒤 새 버전을 추가한다.
                        for (String file : new String[]{"V001__common_constraints.sql","V002__purchase_order_unit.sql","V003__owner_board_category.sql"}) {
                            ClassPathResource resource = new ClassPathResource("db/constraints/"+file);
                            ScriptUtils.executeSqlScript(connection, resource);
                            String text = resource.getContentAsString(StandardCharsets.UTF_8).replace("\r\n","\n").replace('\r','\n');
                            existingHistory.put(Integer.parseInt(file.substring(1,4)), java.util.HexFormat.of().formatHex(
                                    java.security.MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))));
                        }
                        jdbc.execute("CREATE TABLE common_schema_history(version INT NOT NULL PRIMARY KEY,script_name VARCHAR(255) NOT NULL,checksum CHAR(64) NOT NULL,applied_at DATETIME(6) NOT NULL)");
                        for (Map.Entry<Integer,String> entry : existingHistory.entrySet()) {
                            String file = switch(entry.getKey()) {
                                case 1 -> "V001__common_constraints.sql"; case 2 -> "V002__purchase_order_unit.sql"; default -> "V003__owner_board_category.sql";
                            };
                            jdbc.update("INSERT INTO common_schema_history VALUES(?,?,?,UTC_TIMESTAMP(6))",entry.getKey(),file,entry.getValue());
                        }
                    }
                    jdbc.update("INSERT INTO owner(id, email,signup_method,password_hash,display_name,created_at,updated_at) VALUES(?, 'schema177@example.test','EMAIL','hash','스키마 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", OwnerFixture.nextId(jdbc));
                    jdbc.update("INSERT INTO store(owner_id,name,created_at,updated_at) VALUES(1,'점포',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
                    jdbc.update("INSERT INTO staff(owner_id,login_id,password_hash,display_name,created_at,updated_at) VALUES(1,'schema177','hash','스키마 점원',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
                    if (legacy) {
                        ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V010__handover_board.sql"));
                        jdbc.update("""
                                INSERT INTO handover_post (id, store_id, author_staff_id, category, title, content, created_at, updated_at, deleted_at)
                                VALUES (-1, 1, 1, 'GENERAL', '기존 글', '기존 원문', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                                """);
                        jdbc.update("""
                                INSERT INTO handover_post_comment (id, handover_post_id, author_staff_id, content, created_at, updated_at, deleted_at)
                                VALUES (-1, -1, 1, '기존 댓글', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                                """);
                        ScriptUtils.executeSqlScript(connection, new ClassPathResource("db/migration/V012__handover_delete_actor.sql"));
                    }
                    if (legacy) env.setActiveProfiles("dev");
                    new CommonSchema(jdbc,env).afterPropertiesSet();
                    new CommonSchema(jdbc,env).afterPropertiesSet();
                    if (legacy) {
                        assertThat(jdbc.queryForObject("SELECT content FROM handover_post WHERE id=-1 AND deleted_at IS NOT NULL AND deleted_by_owner_id IS NULL", String.class))
                                .isEqualTo("기존 원문");
                        assertThat(jdbc.queryForObject("SELECT content FROM handover_post_comment WHERE id=-1 AND deleted_at IS NOT NULL AND deleted_by_owner_id IS NULL", String.class))
                                .isEqualTo("기존 댓글");
                    }
                    for (Map.Entry<Integer,String> entry : existingHistory.entrySet())
                        assertThat(jdbc.queryForObject("SELECT checksum FROM common_schema_history WHERE version=?",String.class,entry.getKey())).isEqualTo(entry.getValue());
                    String post = "INSERT INTO handover_post(store_id,author_owner_id,author_staff_id,category,title,content,created_at,updated_at) VALUES(1,?,?,?,'제목','원문',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))";
                    jdbc.update(post,1,null,"GENERAL");
                    jdbc.update(post,null,1,"INVENTORY");
                    jdbc.update(post,1,null,"FACILITY");
                    jdbc.update(post,null,1,"CUSTOMER_SERVICE");
                    for (Object[] authors : new Object[][]{{null,null},{1,1}}) {
                        assertThatThrownBy(() -> jdbc.update(post,authors[0],authors[1],"GENERAL")).hasRootCauseMessage("Check constraint 'ck_handover_post_author' is violated.");
                    }
                    for (String category : new String[]{"general","General","UNKNOWN"}) {
                        assertThatThrownBy(() -> jdbc.update(post,1,null,category)).hasRootCauseMessage("Check constraint 'ck_handover_post_category' is violated.");
                    }
                    assertThatThrownBy(() -> jdbc.update(post,999,null,"GENERAL")).isInstanceOf(DataIntegrityViolationException.class);
                    String comment = "INSERT INTO handover_post_comment(handover_post_id,author_owner_id,author_staff_id,content,created_at,updated_at) VALUES(?,?,?,'원문',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))";
                    jdbc.update(comment,1,1,null);
                    jdbc.update(comment,1,null,1);
                    assertThatThrownBy(() -> jdbc.update(comment,1,null,null)).hasRootCauseMessage("Check constraint 'ck_handover_comment_author' is violated.");
                    assertThatThrownBy(() -> jdbc.update(comment,1,1,1)).hasRootCauseMessage("Check constraint 'ck_handover_comment_author' is violated.");
                    assertThatThrownBy(() -> jdbc.update(comment,999,1,null)).isInstanceOf(DataIntegrityViolationException.class);
                    assertThatThrownBy(() -> jdbc.update(comment,1,null,999)).isInstanceOf(DataIntegrityViolationException.class);
                    assertThat(jdbc.queryForObject("SELECT display_name FROM owner WHERE id=1",String.class)).isEqualTo("스키마 점주");
                    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM handover_post WHERE deleted_at IS NULL",Long.class)).isEqualTo(4);
                    for (String table : new String[]{"handover_post", "handover_post_comment"}) {
                        assertThatThrownBy(() -> jdbc.update("UPDATE " + table + " SET deleted_by_owner_id=1 WHERE id=1"))
                                .hasRootCauseMessage("Check constraint '" +
                                        (table.equals("handover_post") ? "ck_handover_post_delete_actor" : "ck_handover_comment_delete_actor") +
                                        "' is violated.");
                        assertThatThrownBy(() -> jdbc.update("UPDATE " + table + " SET deleted_by_owner_id=999, deleted_at=UTC_TIMESTAMP(6) WHERE id=1"))
                                .isInstanceOf(DataIntegrityViolationException.class);
                        assertThat(jdbc.update("UPDATE " + table + " SET deleted_by_owner_id=1, deleted_at=UTC_TIMESTAMP(6) WHERE id=1"))
                                .isEqualTo(1);
                    }
                } finally {
                    connection.setCatalog(original);
                    jdbc.execute("DROP DATABASE "+database);
                }
            }
        }
    }
}
