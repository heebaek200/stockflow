package com.stockflow.stockflow.translation;

import static org.assertj.core.api.Assertions.*;
import com.stockflow.stockflow._core.config.CommonSchema;
import java.sql.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.mock.env.MockEnvironment;

/** 신규·기존 DB에 같은 저장 구조를 적용하고 원문·삭제 상태·기존 참조가 유지되는지 확인한다. */
@EnabledIfEnvironmentVariable(named="TRANSLATION_SCHEMA_DB_URL",matches=".+")
class TranslationStorageSchemaTest {
    @ParameterizedTest
    @ValueSource(booleans={true,false})
    void legacyAndNewSchemaPreserveDataAndEnforceTranslationKeys(boolean legacy) throws Exception {
        String database="sf_tr_schema_"+UUID.randomUUID().toString().replace("-","");
        try(Connection connection=DriverManager.getConnection(System.getenv("TRANSLATION_SCHEMA_DB_URL"),
                System.getenv("DB_USERNAME"),System.getenv("DB_PASSWORD"))) {
            String original=connection.getCatalog();
            var jdbc=new JdbcTemplate(new SingleConnectionDataSource(connection,true));
            jdbc.execute("CREATE DATABASE "+database+" CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
            try {
                connection.setCatalog(database);
                String schema=new ClassPathResource("db/schema.sql").getContentAsString(StandardCharsets.UTF_8);
                if(legacy) schema=schema.substring(0,schema.indexOf("CREATE TABLE translation_entry ("))
                        .replaceAll("(?m)^.*translation_source_version.*\\R","");
                ScriptUtils.executeSqlScript(connection,new ByteArrayResource(schema.getBytes(StandardCharsets.UTF_8)));
                seed(jdbc);
                var postBefore=jdbc.queryForMap("SELECT title,content,deleted_at,owner_id,created_at FROM owner_post WHERE id=1");
                if(legacy) ScriptUtils.executeSqlScript(connection,new ClassPathResource("db/migration/V012__translation_storage.sql"));
                var environment=new MockEnvironment(); environment.setActiveProfiles("ci");
                new CommonSchema(jdbc,environment).afterPropertiesSet();
                assertThat(jdbc.queryForMap("SELECT title,content,deleted_at,owner_id,created_at FROM owner_post WHERE id=1")).isEqualTo(postBefore);
                for(String table:new String[]{"owner_post","owner_post_comment","handover_post","handover_post_comment","item"}) {
                    assertThat(jdbc.queryForObject("SELECT translation_source_version FROM "+table+" WHERE id=1",Long.class)).isEqualTo(1);
                    assertThatThrownBy(() -> jdbc.update("UPDATE "+table+" SET translation_source_version=0 WHERE id=1"))
                            .isInstanceOf(org.springframework.dao.DataAccessException.class);
                }
                assertThat(jdbc.queryForObject("SELECT content FROM owner_post_comment WHERE id=1",String.class)).isEqualTo("기존 댓글");
                assertThat(jdbc.queryForObject("SELECT deleted_at IS NOT NULL FROM handover_post WHERE id=1",Boolean.class)).isTrue();
                assertThat(jdbc.queryForObject("SELECT name FROM item WHERE id=1",String.class)).isEqualTo("기존 품목");
                assertThat(jdbc.queryForObject("""
                        SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics
                        WHERE table_schema=DATABASE() AND table_name='translation_entry' AND index_name='uq_translation_source'
                        """,String.class)).isEqualTo("resource_type,resource_id,field_name,source_version,target_language,policy_version");
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='translation_cleanup_lease'",Long.class)).isOne();
                for(String[] invalid:new String[][]{{"OWNER_POST","name","en","PENDING"},{"ITEM","name","EN","PENDING"},
                        {"OWNER_POST","title","en","UNKNOWN"}}) {
                    assertThatThrownBy(() -> jdbc.update("""
                            INSERT INTO translation_entry(resource_type,resource_id,field_name,source_version,target_language,policy_version,
                              requested_by_type,requested_by_id,status,created_at,updated_at)
                            VALUES (?,1,?,1,?,'test-policy','OWNER',1,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                            """,invalid[0],invalid[1],invalid[2],invalid[3]))
                            .isInstanceOf(org.springframework.dao.DataAccessException.class);
                }
            } finally {
                connection.setCatalog(original);
                jdbc.execute("DROP DATABASE "+database);
            }
        }
    }

    private static void seed(JdbcTemplate jdbc) {
        jdbc.update("INSERT INTO owner(id,email,signup_method,password_hash,display_name,created_at,updated_at) VALUES (1,'schema@example.test','EMAIL','hash','기존 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        jdbc.update("INSERT INTO store(id,owner_id,name,created_at,updated_at) VALUES (1,1,'기존 점포',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        jdbc.update("INSERT INTO owner_post(id,owner_id,category,title,content,created_at,updated_at) VALUES (1,1,'FREE','기존 제목','기존 내용',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        jdbc.update("INSERT INTO owner_post_comment(id,owner_post_id,owner_id,content,created_at,updated_at) VALUES (1,1,1,'기존 댓글',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        jdbc.update("INSERT INTO handover_post(id,store_id,author_owner_id,category,title,content,created_at,updated_at,deleted_at) VALUES (1,1,1,'GENERAL','삭제 제목','삭제 원문',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        jdbc.update("INSERT INTO handover_post_comment(id,handover_post_id,author_owner_id,content,created_at,updated_at,deleted_at) VALUES (1,1,1,'삭제 댓글',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
        jdbc.update("INSERT INTO item(id,store_id,name,base_unit,item_kind,created_at,updated_at) VALUES (1,1,'기존 품목','EA','INGREDIENT',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))");
    }
}
