package com.stockflow.stockflow._core.config;

import static com.stockflow.stockflow._core.config.CommonSchema.matchesConstraint;
import static com.stockflow.stockflow._core.config.CommonSchema.value;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.List;
import org.springframework.core.io.ClassPathResource;

/** PortOne 전환 SQL을 단계별로 적용하고 실제 스키마를 검증한다. */
public final class PortOneSchema {
    private static final String OLD_CHECK = "chk_payment_provider_code_code";
    private static final String OLD_DEFINITION = "CHECK (provider_code IN ('KAKAOPAY', 'TOSS_PAYMENTS'))";
    private static final String PROVIDER_FK = "fk_payment_provider_code";
    private static final String PROVIDER_CODE_CHECK = "chk_payment_provider_code_allowed";
    private static final String PROVIDER_CODE_DEFINITION = "CHECK (code IN ('KAKAOPAY', 'TOSS_PAYMENTS', 'TOSS_PAY'))";
    private static final String REFUND_INDEX = "uq_refund_portone_idempotency_key";

    private PortOneSchema() {
    }

    /** DB 접속 설정의 대상에 명시적으로 선택한 단계를 적용한다. */
    public static void main(String[] args) throws SQLException {
        if (args.length != 1 || !List.of("expand", "contract", "verify").contains(args[0])) {
            throw new IllegalArgumentException("Choose one phase: expand, contract, verify");
        }
        try (Connection connection = DriverManager.getConnection(
                requiredEnv("DB_URL"), requiredEnv("DB_USERNAME"), requiredEnv("DB_PASSWORD"))) {
            withSchemaLock(connection, () -> {
                if ("expand".equals(args[0])) {
                    expand(connection);
                } else if ("contract".equals(args[0])) {
                    contract(connection);
                }
                verify(connection);
            });
            System.out.println("PortOne schema phase completed: " + args[0]);
        }
    }

    /** 구버전 환불 쓰기를 허용하는 컬럼과 고유 인덱스를 준비한다. */
    static void expand(Connection connection) throws SQLException {
        hasFinalProviderConstraint(connection);
        List<String> sql = statements("V002__portone_expand.sql", 2);
        withShortLockTimeout(connection, () -> {
            if (refundKeyNullability(connection) == null) {
                execute(connection, sql.get(0));
            }
            if (!hasRefundIndex(connection)) {
                execute(connection, sql.get(1));
            }
        });
        verify(connection);
    }

    /** 구버전 종료 이후에만 적용하는 정리 단계다. 완료한 구문은 재실행하지 않는다. */
    static void contract(Connection connection) throws SQLException {
        verify(connection);
        List<String> sql = statements("V003__portone_contract.sql", 7);
        withShortLockTimeout(connection, () -> {
            if (!hasFinalProviderConstraint(connection) && value(connection, """
                    SELECT 1
                      FROM payment
                     WHERE status = 'PENDING'
                     LIMIT 1
                    """) != null) {
                throw new IllegalStateException("Unresolved legacy payment prevents PortOne cutover");
            }
            if ("YES".equals(refundKeyNullability(connection))) {
                if (value(connection, """
                        SELECT 1
                          FROM refund
                         WHERE portone_idempotency_key IS NULL
                           AND status NOT IN ('FAILED', 'SUCCEEDED')
                         LIMIT 1
                        """) != null) {
                    throw new IllegalStateException("Unresolved legacy refund has no PortOne idempotency key");
                }
                execute(connection, sql.get(0));
                execute(connection, sql.get(1));
            }
            if (columnType(connection, "payment", "checkout_redirect_url") != null) {
                execute(connection, sql.get(2));
            }
            if (!hasFinalProviderConstraint(connection)) {
                if (!hasProviderForeignKey(connection)) {
                    execute(connection, sql.get(3));
                    verifyProviderTable(connection);
                    execute(connection, sql.get(4));
                    verifyProviderCodes(connection);
                    addProviderForeignKey(connection, sql.get(5));
                }
                execute(connection, sql.get(6));
            }
        });
        verify(connection);
    }

    /** 확장 상태와 최종 상태를 확인한다. 시연·운영 앱은 기동 시 여기서 DDL을 실행하지 않는다. */
    static void verify(Connection connection) throws SQLException {
        String nullable = refundKeyNullability(connection);
        if (nullable == null || !hasRefundIndex(connection)) {
            throw new IllegalStateException("PortOne schema requires the refund key column and unique index");
        }
        if (hasFinalProviderConstraint(connection) && (!"NO".equals(nullable)
                || columnType(connection, "payment", "checkout_redirect_url") != null)) {
            throw new IllegalStateException("PortOne schema is incomplete after replacing the legacy payment CHECK");
        }
    }

    /** V001의 결제사 CHECK만 검증된 후속 정의로 대체한다. */
    static boolean isReplacedPaymentCheck(Connection connection, String table, String name) throws SQLException {
        return "payment".equals(table) && OLD_CHECK.equals(name)
                && hasProviderForeignKey(connection) && hasFinalProviderConstraint(connection);
    }

    private static boolean hasFinalProviderConstraint(Connection connection) throws SQLException {
        boolean hasForeignKey = hasProviderForeignKey(connection);
        if (hasForeignKey) {
            verifyProviderCodes(connection);
        }
        boolean hasOldCheck = objectExists(connection, "TABLE_CONSTRAINTS", "CONSTRAINT_NAME", "payment", OLD_CHECK);
        if ((!hasOldCheck && !hasForeignKey)
                || (hasOldCheck && !matchesConstraint(connection, "payment", OLD_CHECK, OLD_DEFINITION))) {
            throw new IllegalStateException("Common schema mismatch: payment." + OLD_CHECK);
        }
        return hasForeignKey && !hasOldCheck;
    }

    private static boolean hasProviderForeignKey(Connection connection) throws SQLException {
        if (!objectExists(connection, "TABLE_CONSTRAINTS", "CONSTRAINT_NAME", "payment", PROVIDER_FK)) {
            return false;
        }
        String definition = value(connection, """
                SELECT GROUP_CONCAT(CONCAT(k.COLUMN_NAME, '=', k.REFERENCED_COLUMN_NAME) ORDER BY k.ORDINAL_POSITION)
                  FROM information_schema.KEY_COLUMN_USAGE k
                  JOIN information_schema.REFERENTIAL_CONSTRAINTS r
                    ON r.CONSTRAINT_SCHEMA = k.CONSTRAINT_SCHEMA
                   AND r.CONSTRAINT_NAME = k.CONSTRAINT_NAME
                   AND r.TABLE_NAME = k.TABLE_NAME
                 WHERE k.CONSTRAINT_SCHEMA = DATABASE()
                   AND k.TABLE_NAME = 'payment'
                   AND k.CONSTRAINT_NAME = ?
                   AND k.REFERENCED_TABLE_SCHEMA = DATABASE()
                   AND k.REFERENCED_TABLE_NAME = 'payment_provider_code'
                   AND r.UPDATE_RULE IN ('NO ACTION', 'RESTRICT')
                   AND r.DELETE_RULE IN ('NO ACTION', 'RESTRICT')
                """, PROVIDER_FK);
        if (!"provider_code=code".equals(definition)) {
            throw new IllegalStateException("PortOne schema has an unexpected provider foreign key");
        }
        return true;
    }

    private static void verifyProviderCodes(Connection connection) throws SQLException {
        verifyProviderTable(connection);
        if (!"KAKAOPAY,TOSS_PAY,TOSS_PAYMENTS".equals(value(connection, """
                        SELECT GROUP_CONCAT(code ORDER BY code)
                          FROM payment_provider_code
                        """))) {
            throw new IllegalStateException("PortOne schema has unexpected provider codes");
        }
    }

    private static void verifyProviderTable(Connection connection) throws SQLException {
        String column = value(connection, """
                SELECT COLUMN_TYPE
                  FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE()
                   AND TABLE_NAME = 'payment_provider_code'
                   AND COLUMN_NAME = 'code'
                   AND COLLATION_NAME = 'utf8mb4_0900_ai_ci'
                   AND IS_NULLABLE = 'NO'
                """);
        if (!"varchar(32)".equals(column)
                || !matchesConstraint(connection, "payment_provider_code", "PRIMARY", "UNIQUE (code)")
                || !matchesConstraint(connection, "payment_provider_code", PROVIDER_CODE_CHECK, PROVIDER_CODE_DEFINITION)) {
            throw new IllegalStateException("PortOne schema has an unexpected provider code table");
        }
    }

    private static void addProviderForeignKey(Connection connection, String sql) throws SQLException {
        if (value(connection, """
                SELECT 1
                  FROM payment p
                  LEFT JOIN payment_provider_code pc ON pc.code = p.provider_code
                 WHERE pc.code IS NULL
                 LIMIT 1
                """) != null) {
            throw new IllegalStateException("An existing payment has no matching provider code");
        }
        // 기존 CHECK가 동시 쓰기를 제한한다. 이 세션의 FK 검사만 잠시 꺼서 COPY 없이 FK를 추가한다.
        int previous = Integer.parseInt(value(connection, "SELECT @@SESSION.foreign_key_checks"));
        execute(connection, "SET SESSION FOREIGN_KEY_CHECKS = 0");
        try {
            execute(connection, sql);
        } finally {
            execute(connection, "SET SESSION FOREIGN_KEY_CHECKS = " + previous);
        }
    }

    private static boolean hasRefundIndex(Connection connection) throws SQLException {
        if (!objectExists(connection, "STATISTICS", "INDEX_NAME", "refund", REFUND_INDEX)) {
            return false;
        }
        if (!matchesConstraint(connection, "refund", REFUND_INDEX, "UNIQUE (portone_idempotency_key)")) {
            throw new IllegalStateException("PortOne schema has an unexpected refund key index");
        }
        return true;
    }

    private static String refundKeyNullability(Connection connection) throws SQLException {
        String type = columnType(connection, "refund", "portone_idempotency_key");
        if (type == null) {
            return null;
        }
        String nullable = value(connection, """
                SELECT IS_NULLABLE
                  FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE()
                   AND TABLE_NAME = 'refund'
                   AND COLUMN_NAME = 'portone_idempotency_key'
                   AND CHARACTER_SET_NAME = 'utf8mb4'
                   AND COLUMN_DEFAULT IS NULL
                   AND EXTRA = ''
                """);
        if (!"varchar(100)".equals(type) || nullable == null) {
            throw new IllegalStateException("PortOne schema has an unexpected refund key column");
        }
        return nullable;
    }

    private static String columnType(Connection connection, String table, String column) throws SQLException {
        return value(connection, """
                SELECT COLUMN_TYPE
                  FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE()
                   AND TABLE_NAME = ?
                   AND COLUMN_NAME = ?
                """, table, column);
    }

    private static boolean objectExists(Connection connection, String source, String field, String table, String name)
            throws SQLException {
        return value(connection, """
                SELECT 1
                  FROM information_schema.%s
                 WHERE TABLE_SCHEMA = DATABASE()
                   AND TABLE_NAME = ?
                   AND %s = ?
                 LIMIT 1
                """.formatted(source, field), table, name) != null;
    }

    private static String requiredEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing environment variable: " + name);
        }
        return value;
    }

    private static List<String> statements(String filename, int count) {
        try {
            List<String> commands = Arrays.stream(new ClassPathResource("db/migration/" + filename)
                            .getContentAsString(StandardCharsets.UTF_8).split(";"))
                    .map(String::strip).filter(command -> !command.isEmpty()).toList();
            if (commands.size() != count) {
                throw new IllegalStateException("Unexpected statement count: " + filename);
            }
            return commands;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** 앱 기동 및 수동 적용을 같은 DB 단위 잠금으로 직렬화한다. */
    static void withSchemaLock(Connection connection, SqlAction action) throws SQLException {
        String lock = "stockflow-schema:" + connection.getCatalog();
        if (!"1".equals(value(connection, "SELECT GET_LOCK(?, 30)", lock))) {
            throw new IllegalStateException("Unable to acquire the schema startup lock");
        }
        try {
            action.run();
        } finally {
            value(connection, "SELECT RELEASE_LOCK(?)", lock);
        }
    }

    private static void withShortLockTimeout(Connection connection, SqlAction action) throws SQLException {
        int metadataTimeout = Integer.parseInt(value(connection, "SELECT @@SESSION.lock_wait_timeout"));
        int rowTimeout = Integer.parseInt(value(connection, "SELECT @@SESSION.innodb_lock_wait_timeout"));
        execute(connection, "SET SESSION lock_wait_timeout = 5, SESSION innodb_lock_wait_timeout = 5");
        try {
            action.run();
        } finally {
            execute(connection, "SET SESSION lock_wait_timeout = " + metadataTimeout
                    + ", SESSION innodb_lock_wait_timeout = " + rowTimeout);
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    @FunctionalInterface
    interface SqlAction {
        void run() throws SQLException;
    }
}
