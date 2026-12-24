package com.stockflow.stockflow._core.config;

import com.stockflow.stockflow.account.OwnerFixture;


import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.Future;
import java.util.concurrent.ExecutorService;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.mock.env.MockEnvironment;

/** 독립 MySQL 8.4 테스트 서버의 임시 스키마에서 공통 제약 적용을 검증한다. */
@EnabledIfEnvironmentVariable(named = "SCHEMA_TEST_DB_URL", matches = ".+")
class CommonSchemaVersioningTests {
    private static final String TEST_DATABASE = "stockflow_schema_test";
    private static final String V001 = "db/constraints/V001__common_constraints.sql";
    private static final String V002 = "db/constraints/V002__purchase_order_unit.sql";
    private static final String LOCAL_EMAIL_DEFINITION = "VARCHAR(254) GENERATED ALWAYS AS "
            + "(CASE WHEN signup_method = 'EMAIL' THEN LOWER(TRIM(email)) END) VIRTUAL";

    @TempDir Path fixtures;
    private String database;

    @BeforeEach
    void prepareDatabase() throws SQLException {
        try (Connection connection = connectToTestServer()) {
            assertThat(jdbc(connection).queryForObject("SELECT VERSION()", String.class)).startsWith("8.4.");
            // The database name is also part of the application's MySQL named lock.
            String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 20);
            String name = TEST_DATABASE + "_" + suffix;
            jdbc(connection).execute("CREATE DATABASE " + name + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
            database = name;
            connection.setCatalog(database);
            executeScript(connection, "db/schema.sql");
        }
    }

    @AfterEach
    void removeDatabase() throws SQLException {
        if (database != null) {
            try (Connection connection = connectToTestServer()) {
                jdbc(connection).execute("DROP DATABASE " + database);
            }
        }
    }

    /** 기존 DB에 판매·출고 요청 테이블을 추가한 후 공통 제약을 적용해도 실입고 키는 보존된다. */
    @Test
    void preservesReceiptKeysWhenAddingDeductionRequests() throws Exception {
        try (Connection connection = connectToDatabase()) {
            JdbcTemplate jdbc = jdbc(connection);
            // 테스트마다 새로 만든 격리 DB에서 V013 적용 전 상태를 재현한다.
            jdbc.execute("DROP TABLE stock_deduction_request");
            String key = UUID.randomUUID().toString();
            jdbc.update("""
                    INSERT INTO stock_receipt_request
                        (store_id, actor_type, actor_account_id, request_key, request_hash, response_body)
                    VALUES (1, 'OWNER', 1, ?, UNHEX(SHA2('receipt', 256)), JSON_OBJECT('id', 123))
                    """, key);
            executeScript(connection, "db/migration/V013__stock_deduction_request.sql");
            executeScript(connection, "db/constraints/V007__stock_deduction_request_checks.sql");
            assertThat(jdbc.queryForObject("""
                    SELECT JSON_UNQUOTE(JSON_EXTRACT(response_body, '$.id')) FROM stock_receipt_request
                    WHERE request_key = ? AND request_hash = UNHEX(SHA2('receipt', 256))
                    """, String.class, key)).isEqualTo("123");

            // 동일 작업자의 같은 키도 판매와 출고는 독립적이며 정의하지 않은 API는 거절한다.
            String insert = """
                    INSERT INTO stock_deduction_request
                        (store_id, actor_type, actor_account_id, api_type, request_key, request_hash)
                    VALUES (1, 'OWNER', 1, ?, ?, UNHEX(SHA2('deduction', 256)))
                    """;
            for (String api : List.of("SALES", "ISSUES")) {
                assertThat(jdbc.update(insert, api, key)).isOne();
            }
            assertThatThrownBy(() -> jdbc.update(insert, "UNKNOWN", key))
                    .hasStackTraceContaining("ck_stock_deduction_request_api_type");
        }
    }

    @Test
    void appliesVersionsInOrderAndDoesNotRepeatDdlOnRestart() throws Exception {
        writeFixture("V010__generated_name_unique.sql", """
                ALTER TABLE owner ADD CONSTRAINT uq_owner_test_name UNIQUE (test_name);
                """);
        writeFixture("V008__generated_name.sql", """
                ALTER TABLE owner ADD COLUMN test_name VARCHAR(100)
                  GENERATED ALWAYS AS (LOWER(display_name)) VIRTUAL;
                """);

        try (Connection connection = connectToDatabase()) {
            JdbcTemplate jdbc = jdbc(connection);
            assertThat(start(jdbc, "dev")).isPositive();
            assertThat(appliedVersions(jdbc)).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 10);
            insertOwner(jdbc, "first@example.test", "EMAIL", "Test name");
            assertThatThrownBy(() -> insertOwner(jdbc, "second@example.test", "EMAIL", "TEST NAME"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
        try (Connection connection = connectToDatabase()) {
            JdbcTemplate jdbc = jdbc(connection);
            assertThat(start(jdbc, "dev")).isZero();
            assertThat(appliedVersions(jdbc)).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 10);
        }
    }

    @Test
    void migratesLegacyPaymentSchemaAndPreservesOldWritesUntilContract() throws Exception {
        try (Connection connection = connectToDatabase()) {
            JdbcTemplate jdbc = jdbc(connection);
            jdbc.execute("ALTER TABLE refund DROP INDEX uq_refund_portone_idempotency_key, "
                    + "DROP COLUMN portone_idempotency_key");
            jdbc.execute("ALTER TABLE payment ADD COLUMN checkout_redirect_url TEXT NULL");
            executeScript(connection, V001);
            executeScript(connection, V002);
            executeScript(connection, "db/constraints/V003__owner_board_category.sql");
            executeScript(connection, "db/constraints/V004__handover_board_checks.sql");
            executeScript(connection, "db/constraints/V005__stock_mail_snapshot_checks.sql");
            executeScript(connection, "db/constraints/V006__handover_delete_actor_checks.sql");
            executeScript(connection, "db/constraints/V007__stock_deduction_request_checks.sql");
            long owner = insertOwner(jdbc, "legacy@example.test", "EMAIL", "Legacy owner");
            jdbc.update("""
                    INSERT INTO payment
                        (id, owner_id, provider_code, request_key, merchant_order_id, amount, status, requested_at)
                    VALUES (1, ?, 'TOSS_PAYMENTS', 'legacy-order', 'direct-order', 9900, 'APPROVED', UTC_TIMESTAMP(6))
                    """, owner);

            PortOneSchema.expand(connection);
            assertThat(CommonSchema.matchesConstraint(connection, "payment", "chk_payment_provider_code_code",
                    "CHECK (provider_code IN ('KAKAOPAY', 'TOSS_PAYMENTS'))")).isTrue();
            assertThat(CommonSchema.value(connection, "SELECT checkout_redirect_url FROM payment WHERE id = 1"))
                    .isNull();
            jdbc.update("UPDATE payment SET status = 'PENDING' WHERE id = 1");
            assertThatThrownBy(() -> PortOneSchema.contract(connection))
                    .hasMessageContaining("Unresolved legacy payment");
            jdbc.update("UPDATE payment SET status = 'APPROVED' WHERE id = 1");
            jdbc.update("""
                    INSERT INTO refund (id, payment_id, request_key, amount, status, requested_at)
                    VALUES (1, 1, 'legacy-refund', 9900, 'PENDING', UTC_TIMESTAMP(6))
                    """);
            assertThat(start(jdbc, "demo")).isZero();
            assertThatThrownBy(() -> PortOneSchema.contract(connection))
                    .hasMessageContaining("Unresolved legacy refund");
            jdbc.update("UPDATE refund SET status = 'SUCCEEDED', resolved_at = UTC_TIMESTAMP(6) WHERE id = 1");

            PortOneSchema.contract(connection);
            long before = alterCount(jdbc);
            PortOneSchema.expand(connection);
            PortOneSchema.contract(connection);
            assertThat(alterCount(jdbc)).isEqualTo(before);
            assertThat(start(jdbc, "prod")).isZero();
            assertThat(jdbc.queryForObject("SELECT provider_code FROM payment WHERE id = 1", String.class))
                    .isEqualTo("TOSS_PAYMENTS");
            assertThat(jdbc.queryForObject("SELECT portone_idempotency_key FROM refund WHERE id = 1", String.class))
                    .isEqualTo("legacy-refund:1");
            assertThatThrownBy(() -> jdbc.update("UPDATE refund SET portone_idempotency_key = NULL WHERE id = 1"))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> jdbc.update("UPDATE payment SET provider_code = 'INVALID' WHERE id = 1"))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThat(jdbc.update("UPDATE payment SET provider_code = 'TOSS_PAY' WHERE id = 1")).isEqualTo(1);
        }
    }

    @Test
    void freshSchemaReachesSameFinalProviderConstraintAndVerifiesWithoutDdl() throws Exception {
        try (Connection connection = connectToDatabase()) {
            JdbcTemplate jdbc = jdbc(connection);
            executeScript(connection, V001);
            executeScript(connection, V002);
            executeScript(connection, "db/constraints/V003__owner_board_category.sql");
            executeScript(connection, "db/constraints/V004__handover_board_checks.sql");
            executeScript(connection, "db/constraints/V005__stock_mail_snapshot_checks.sql");
            executeScript(connection, "db/constraints/V006__handover_delete_actor_checks.sql");
            executeScript(connection, "db/constraints/V007__stock_deduction_request_checks.sql");
            PortOneSchema.contract(connection);
            assertThat(start(jdbc, "demo")).isZero();
            assertThat(jdbc.queryForList("SELECT code FROM payment_provider_code ORDER BY code", String.class))
                    .containsExactly("KAKAOPAY", "TOSS_PAY", "TOSS_PAYMENTS");
        }
    }

    @Test
    void resumesExpansionAfterMetadataLockTimeoutWithExistingColumn() throws Exception {
        try (Connection blocker = connectToDatabase(); Connection migration = connectToDatabase()) {
            executeScript(migration, V001);
            executeScript(migration, V002);
            executeScript(migration, "db/constraints/V003__owner_board_category.sql");
            executeScript(migration, "db/constraints/V004__handover_board_checks.sql");
            executeScript(migration, "db/constraints/V005__stock_mail_snapshot_checks.sql");
            executeScript(migration, "db/constraints/V006__handover_delete_actor_checks.sql");
            executeScript(migration, "db/constraints/V007__stock_deduction_request_checks.sql");
            jdbc(migration).execute("ALTER TABLE refund DROP INDEX uq_refund_portone_idempotency_key");
            blocker.setAutoCommit(false);
            jdbc(blocker).queryForObject("SELECT COUNT(*) FROM refund", Long.class);
            try {
                assertThatThrownBy(() -> PortOneSchema.expand(migration))
                        .isInstanceOf(SQLException.class).hasMessageContaining("Lock wait timeout");
            } finally {
                blocker.rollback();
            }
            PortOneSchema.expand(migration);
            assertThat(start(jdbc(migration), "demo")).isZero();
        }
    }

    @Test
    void recordsExistingV001WithoutDdlAndPreservesDataAndConstraints() throws Exception {
        try (Connection connection = connectToDatabase()) {
            executeScript(connection, V001);
            executeScript(connection, V002);
            executeScript(connection, "db/constraints/V003__owner_board_category.sql");
            executeScript(connection, "db/constraints/V004__handover_board_checks.sql");
            executeScript(connection, "db/constraints/V005__stock_mail_snapshot_checks.sql");
            executeScript(connection, "db/constraints/V006__handover_delete_actor_checks.sql");
            executeScript(connection, "db/constraints/V007__stock_deduction_request_checks.sql");
            JdbcTemplate jdbc = jdbc(connection);
            long owner = insertOwner(jdbc, "schema-test@example.test", "EMAIL", "Schema test");
            assertThat(historyTableCount(jdbc)).isZero();

            assertThat(start(jdbc, "dev")).isZero();
            assertThat(appliedVersions(jdbc)).containsExactly(1, 2, 3, 4, 5, 6, 7);
            assertThat(jdbc.queryForObject("SELECT display_name FROM owner WHERE id = ?", String.class, owner))
                    .isEqualTo("Schema test");
            assertThatThrownBy(() -> insertOwner(jdbc, " SCHEMA-TEST@EXAMPLE.TEST ", "EMAIL", "Duplicate"))
                    .isInstanceOf(DataIntegrityViolationException.class);

            jdbc.update("""
                    INSERT INTO store (owner_id, name, created_at, updated_at)
                    VALUES (?, 'Test store', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                    """, owner);
            Long store = jdbc.queryForObject("SELECT id FROM store WHERE owner_id = ?", Long.class, owner);
            String itemInsert = """
                    INSERT INTO item (store_id, name, base_unit, item_kind, created_at, updated_at)
                    VALUES (?, ?, 'G', 'INGREDIENT', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                    """;
            assertThat(jdbc.update(itemInsert, store, "Coffee beans")).isEqualTo(1);
            assertThatThrownBy(() -> jdbc.update(itemInsert, store, " Coffee beans "))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> jdbc.update("UPDATE item SET shortage_threshold = -1 WHERE store_id = ?", store))
                    .hasRootCauseMessage("Check constraint 'chk_item_3' is violated.");

            long socialOwnerOne = insertOwner(jdbc, "social-one@example.test", "GOOGLE", "Social one");
            long socialOwnerTwo = insertOwner(jdbc, "social-two@example.test", "GOOGLE", "Social two");
            String identityInsert = """
                    INSERT INTO owner_social_identity (owner_id, provider_code, provider_subject, created_at)
                    VALUES (?, 'GOOGLE', ?, UTC_TIMESTAMP(6))
                    """;
            assertThat(jdbc.update(identityInsert, socialOwnerOne, "CaseSensitive")).isEqualTo(1);
            assertThat(jdbc.update(identityInsert, socialOwnerTwo, "casesensitive")).isEqualTo(1);
        }
    }

    @Test
    void serializesTwoInstancesApplyingTheSameVersion() throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Long> first = executor.submit(() -> awaitAndStart(ready, start));
            Future<Long> second = executor.submit(() -> awaitAndStart(ready, start));
            assertThat(ready.await(15, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(List.of(first.get(45, TimeUnit.SECONDS), second.get(45, TimeUnit.SECONDS)))
                    .containsOnlyOnce(0L).anyMatch(count -> count > 0);
        }

        try (Connection connection = connectToDatabase()) {
            assertThat(appliedVersions(jdbc(connection))).containsExactly(1, 2, 3, 4, 5, 6, 7);
        }
    }

    @Test
    void retainsSuccessfulDdlWithoutRecordingFailedVersionAndResumesAfterRepair() throws Exception {
        writeFixture("V008__owner_display_checks.sql", """
                ALTER TABLE owner ADD CONSTRAINT chk_test_nonempty CHECK (CHAR_LENGTH(display_name) > 0);
                ALTER TABLE owner ADD CONSTRAINT chk_test_minimum CHECK (CHAR_LENGTH(display_name) >= 10);
                """);
        try (Connection connection = connectToDatabase()) {
            JdbcTemplate jdbc = jdbc(connection);
            long owner = insertOwner(jdbc, "partial@example.test", "EMAIL", "Short");
            assertThatThrownBy(() -> start(jdbc, "dev"))
                    .hasMessageContaining("V008__owner_display_checks.sql")
                    .hasRootCauseMessage("Check constraint 'chk_test_minimum' is violated.");
            assertThat(appliedVersions(jdbc)).containsExactly(1, 2, 3, 4, 5, 6, 7);
            assertThat(ownerConstraintExists(jdbc, "chk_test_nonempty")).isTrue();
            assertThat(ownerConstraintExists(jdbc, "chk_test_minimum")).isFalse();

            jdbc.update("UPDATE owner SET display_name = 'Repaired name' WHERE id = ?", owner);
            assertThat(start(jdbc, "dev")).isEqualTo(1);
            assertThat(appliedVersions(jdbc)).containsExactly(1, 2, 3, 4, 5, 6, 7, 8);
            assertThat(ownerConstraintExists(jdbc, "chk_test_minimum")).isTrue();
        }
    }

    @Test
    void refusesToModifyAnUnexpectedExistingColumnDefinition() throws Exception {
        try (Connection connection = connectToDatabase()) {
            JdbcTemplate jdbc = jdbc(connection);
            jdbc.execute("""
                    ALTER TABLE owner_social_identity MODIFY COLUMN provider_subject
                        VARCHAR(254) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL
                    """);

            assertThatThrownBy(() -> start(jdbc, "dev"))
                    .hasRootCauseMessage("Common schema mismatch: owner_social_identity.provider_subject");
            assertThat(appliedVersions(jdbc)).isEmpty();
            assertThat(jdbc.queryForObject("""
                    SELECT CHARACTER_MAXIMUM_LENGTH FROM information_schema.COLUMNS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'owner_social_identity'
                      AND COLUMN_NAME = 'provider_subject'
                    """, Integer.class)).isEqualTo(254);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "VARCHAR(253)|VIRTUAL",
            "CHAR(254)|VIRTUAL",
            "VARCHAR(254) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_as_cs|VIRTUAL",
            "VARCHAR(254)|STORED",
    })
    void rejectsGeneratedColumnDriftWithoutRecordingV001(String definition) throws Exception {
        String[] parts = definition.split("\\|", 2);
        String altered = parts[0] + " GENERATED ALWAYS AS "
                + "(CASE WHEN signup_method = 'EMAIL' THEN LOWER(TRIM(email)) END) " + parts[1];
        try (Connection connection = connectToDatabase()) {
            executeAlteredV001(connection, LOCAL_EMAIL_DEFINITION, altered);
            assertRejectedWithoutRecordingV001(jdbc(connection), "owner.local_email");
        }
    }

    @Test
    void rejectsPrefixUniqueIndexWithoutRecordingItsVersion() throws Exception {
        writeFixture("V008__provider_subject_unique.sql", """
                ALTER TABLE owner_social_identity
                  ADD CONSTRAINT uq_test_provider_subject UNIQUE (provider_subject);
                """);
        try (Connection connection = connectToDatabase()) {
            JdbcTemplate jdbc = jdbc(connection);
            jdbc.execute("""
                    ALTER TABLE owner_social_identity
                      ADD CONSTRAINT uq_test_provider_subject UNIQUE (provider_subject(40))
                    """);

            assertThatThrownBy(() -> start(jdbc, "dev"))
                    .hasMessageContaining("V008__provider_subject_unique.sql")
                    .hasRootCauseMessage("Common schema mismatch: owner_social_identity.uq_test_provider_subject");
            assertThat(appliedVersions(jdbc)).containsExactly(1, 2, 3, 4, 5, 6, 7);
        }
    }

    @Test
    void rejectsCheckWithDifferentLogicalGroupingWithoutRecordingV001() throws Exception {
        try (Connection connection = connectToDatabase()) {
            executeAlteredV001(connection,
                    "((signup_method = 'EMAIL' AND password_hash IS NOT NULL) "
                            + "OR (signup_method <> 'EMAIL' AND password_hash IS NULL))",
                    "(signup_method = 'EMAIL' AND (password_hash IS NOT NULL "
                            + "OR signup_method <> 'EMAIL') AND password_hash IS NULL)");
            assertRejectedWithoutRecordingV001(jdbc(connection), "owner.chk_owner_1");
        }
    }

    @Test
    void demoAndProdRejectMissingConstraintsWithoutIssuingDdl() throws Exception {
        try (Connection connection = connectToDatabase()) {
            JdbcTemplate jdbc = jdbc(connection);
            for (String profile : List.of("demo", "prod")) {
                long before = alterCount(jdbc);
                assertThatThrownBy(() -> start(jdbc, profile))
                        .isInstanceOf(IllegalStateException.class)
                        .hasMessageContaining("owner.local_email");
                assertThat(alterCount(jdbc)).isEqualTo(before);
                assertThat(historyTableCount(jdbc)).isZero();
            }
            executeScript(connection, V001);
            executeScript(connection, V002);
            executeScript(connection, "db/constraints/V003__owner_board_category.sql");
            executeScript(connection, "db/constraints/V004__handover_board_checks.sql");
            executeScript(connection, "db/constraints/V005__stock_mail_snapshot_checks.sql");
            executeScript(connection, "db/constraints/V006__handover_delete_actor_checks.sql");
            executeScript(connection, "db/constraints/V007__stock_deduction_request_checks.sql");
            assertThat(start(jdbc, "demo")).isZero();
            assertThat(start(jdbc, "prod")).isZero();
            assertThat(historyTableCount(jdbc)).isZero();
        }
    }

    private long awaitAndStart(CountDownLatch ready, CountDownLatch start) throws Exception {
        try (Connection connection = connectToDatabase()) {
            ready.countDown();
            if (!start.await(15, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting for concurrent schema start");
            }
            return start(jdbc(connection), "dev");
        }
    }

    private long start(JdbcTemplate jdbc, String profile) throws Exception {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profile);
        Thread thread = Thread.currentThread();
        ClassLoader parent = thread.getContextClassLoader();
        try (URLClassLoader loader = new URLClassLoader(new URL[]{fixtures.toUri().toURL()}, parent)) {
            thread.setContextClassLoader(loader);
            long before = alterCount(jdbc);
            new CommonSchema(jdbc, environment).afterPropertiesSet();
            return alterCount(jdbc) - before;
        } finally {
            thread.setContextClassLoader(parent);
        }
    }

    private void writeFixture(String name, String sql) throws Exception {
        Path directory = Files.createDirectories(fixtures.resolve("db/constraints"));
        Files.writeString(directory.resolve(name), sql);
    }

    private void assertRejectedWithoutRecordingV001(JdbcTemplate jdbc, String schemaObject) {
        assertThatThrownBy(() -> start(jdbc, "dev"))
                .hasMessageContaining("V001__common_constraints.sql")
                .hasRootCauseMessage("Common schema mismatch: " + schemaObject);
        assertThat(appliedVersions(jdbc)).isEmpty();
    }

    private static void executeAlteredV001(Connection connection, String original, String replacement)
            throws Exception {
        String sql = new ClassPathResource(V001).getContentAsString(StandardCharsets.UTF_8);
        assertThat(sql).containsOnlyOnce(original);
        byte[] altered = sql.replace(original, replacement).getBytes(StandardCharsets.UTF_8);
        ScriptUtils.executeSqlScript(connection, new ByteArrayResource(altered, V001));
    }

    private Connection connectToTestServer() throws SQLException {
        Connection connection = DriverManager.getConnection(System.getenv("SCHEMA_TEST_DB_URL"),
                System.getenv("SCHEMA_TEST_DB_USERNAME"), System.getenv("SCHEMA_TEST_DB_PASSWORD"));
        if (!TEST_DATABASE.equals(connection.getCatalog())) {
            connection.close();
            throw new IllegalStateException("SCHEMA_TEST_DB_URL must select " + TEST_DATABASE);
        }
        return connection;
    }

    private Connection connectToDatabase() throws SQLException {
        Connection connection = connectToTestServer();
        try {
            connection.setCatalog(database);
            return connection;
        } catch (SQLException failure) {
            connection.close();
            throw failure;
        }
    }

    private static JdbcTemplate jdbc(Connection connection) {
        return new JdbcTemplate(new SingleConnectionDataSource(connection, true));
    }

    private static void executeScript(Connection connection, String path) {
        ScriptUtils.executeSqlScript(connection, new ClassPathResource(path));
    }

    private static long alterCount(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SHOW SESSION STATUS WHERE Variable_name = 'Com_alter_table'",
                (row, index) -> row.getLong("Value"));
    }

    private static List<Integer> appliedVersions(JdbcTemplate jdbc) {
        return jdbc.queryForList("SELECT version FROM common_schema_history ORDER BY version", Integer.class);
    }

    private static int historyTableCount(JdbcTemplate jdbc) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.TABLES
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'common_schema_history'
                """, Integer.class);
    }

    private static boolean ownerConstraintExists(JdbcTemplate jdbc, String name) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'owner' AND CONSTRAINT_NAME = ?
                """, Integer.class, name) == 1;
    }

    private static long insertOwner(JdbcTemplate jdbc, String email, String method, String name) {
        jdbc.update("""
                INSERT INTO owner (id, email, signup_method, password_hash, display_name, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, OwnerFixture.nextId(jdbc), email, method, "EMAIL".equals(method) ? "fixture-hash" : null, name);
        return jdbc.queryForObject("SELECT id FROM owner WHERE email = ?", Long.class, email);
    }
}
