package com.stockflow.stockflow.account;

import static org.assertj.core.api.Assertions.*;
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

/** 격리 MySQL에서 신규·기존 스키마의 기본값과 정확한 언어 제약을 확인한다. */
@EnabledIfEnvironmentVariable(named="LANGUAGE_SCHEMA_DB_URL",matches=".+")
class PreferredLanguageSchemaTest {
    @ParameterizedTest
    @ValueSource(booleans={true,false})
    void defaultsAndExactConstraintsMatchForLegacyAndNewSchemas(boolean legacy) throws Exception {
        String database="stockflow_language_schema_"+UUID.randomUUID().toString().replace("-","");
        try(Connection connection=DriverManager.getConnection(System.getenv("LANGUAGE_SCHEMA_DB_URL"),
                System.getenv("DB_USERNAME"),System.getenv("DB_PASSWORD"))) {
            String original=connection.getCatalog();
            var jdbc=new JdbcTemplate(new SingleConnectionDataSource(connection,true));
            jdbc.execute("CREATE DATABASE "+database+" CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
            try {
                connection.setCatalog(database);
                String schema=new ClassPathResource("db/schema.sql").getContentAsString(StandardCharsets.UTF_8);
                if(legacy) schema=schema.replaceAll("(?m)^.*preferred_language.*\\R","");
                ScriptUtils.executeSqlScript(connection,new ByteArrayResource(schema.getBytes(StandardCharsets.UTF_8)));
                insertAccounts(jdbc,"legacy@example.test","legacy-staff");
                if(legacy) ScriptUtils.executeSqlScript(connection,new ClassPathResource("db/migration/V011__account_preferred_language.sql"));
                ScriptUtils.executeSqlScript(connection,new ClassPathResource("db/constraints/V005__account_preferred_language.sql"));
                for(String table:new String[]{"owner","staff"}) {
                    assertThat(jdbc.queryForObject("SELECT preferred_language FROM "+table+" WHERE id=1",String.class)).isEqualTo("ko");
                    assertThat(jdbc.queryForObject("SELECT password_hash FROM "+table+" WHERE id=1",String.class)).isEqualTo("preserved-hash");
                    for(String language:new String[]{"ko","en","ja","zh-CN"}) {
                        jdbc.update("UPDATE "+table+" SET preferred_language=? WHERE id=1",language);
                    }
                    for(String invalid:new String[]{"KO","EN","zh-cn","ko "," fr","",null}) {
                        assertThatThrownBy(() -> jdbc.update("UPDATE "+table+" SET preferred_language=? WHERE id=1",invalid))
                                .isInstanceOf(org.springframework.dao.DataAccessException.class)
                                .satisfies(error -> {
                                    var cause=((org.springframework.dao.DataAccessException)error).getMostSpecificCause();
                                    assertThat(cause).isInstanceOf(SQLException.class);
                                    assertThat(((SQLException)cause).getErrorCode()).isIn(3819,1048);
                                });
                    }
                }
                insertAccounts(jdbc,"new@example.test","new-staff");
                assertThat(jdbc.queryForObject("SELECT preferred_language FROM owner WHERE id=2",String.class)).isEqualTo("ko");
                assertThat(jdbc.queryForObject("SELECT preferred_language FROM staff WHERE id=2",String.class)).isEqualTo("ko");
            } finally {
                connection.setCatalog(original);
                jdbc.execute("DROP DATABASE "+database);
            }
        }
    }

    private static void insertAccounts(JdbcTemplate jdbc,String email,String login) {
        jdbc.update("INSERT INTO owner(email,signup_method,password_hash,display_name,created_at,updated_at) VALUES (?,'EMAIL','preserved-hash','보존 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",email);
        jdbc.update("INSERT INTO staff(owner_id,login_id,password_hash,display_name,created_at,updated_at) VALUES (1,?,'preserved-hash','보존 점원',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",login);
    }
}
