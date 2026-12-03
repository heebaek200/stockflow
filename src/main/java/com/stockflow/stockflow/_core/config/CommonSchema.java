package com.stockflow.stockflow._core.config;

import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.List;
import java.util.HexFormat;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.DependsOn;
import org.springframework.core.env.Environment;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Hibernate가 관리하지 않는 MySQL 제약을 적용하거나, 배포 환경에 이미 적용된 제약을 확인한다. */
@Component
@DependsOn("entityManagerFactory")
public class CommonSchema implements InitializingBean {
    private static final Pattern ALTER = Pattern.compile(
            "ALTER TABLE (\\w+)\\s+(ADD COLUMN|MODIFY COLUMN|ADD CONSTRAINT) (\\w+)\\s+(.*)",
            Pattern.DOTALL);
    private static final Pattern MODIFY_VARCHAR = Pattern.compile(
            "VARCHAR\\((\\d+)\\) CHARACTER SET (\\w+) COLLATE (\\w+) (NOT NULL|NULL)");
    private static final Pattern EXPRESSION = Pattern.compile("(?:AS|UNIQUE|CHECK)\\s*\\((.+)\\)$", Pattern.DOTALL);
    private static final String SCRIPT_PATTERN = "classpath*:db/constraints/*.sql";
    private static final Pattern VERSIONED_FILENAME = Pattern.compile(
            "V([0-9]{3,9})__[A-Za-z0-9][A-Za-z0-9_-]*\\.sql");
    private final JdbcTemplate jdbc;
    private final Environment environment;

    public CommonSchema(JdbcTemplate jdbc, Environment environment) {
        this.jdbc = jdbc;
        this.environment = environment;
    }

    /** 모든 프로파일에서 같은 공통 제약을 확인한 뒤 애플리케이션을 기동한다. */
    @Override
    public void afterPropertiesSet() throws Exception {
        List<SchemaVersion> versions = findSchemaVersions();
        boolean verifyOnly = environment.matchesProfiles("demo", "prod");
        boolean persistentApply = !verifyOnly && environment.matchesProfiles("dev");
        boolean apply = !verifyOnly && environment.matchesProfiles("local", "ci", "dev");
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            String lock = "stockflow-schema:" + connection.getCatalog();
            if (!"1".equals(value(connection, "SELECT GET_LOCK(?, 30)", lock))) {
                throw new IllegalStateException("Unable to acquire the schema startup lock");
            }
            try {
                if (persistentApply) {
                    applyPendingVersions(connection, versions);
                } else {
                    for (SchemaVersion version : versions) {
                        for (String sql : version.statements()) {
                            ensure(connection, version.version(), sql, apply);
                        }
                    }
                }
            } finally {
                value(connection, "SELECT RELEASE_LOCK(?)", lock);
            }
            return null;
        });
    }

    private static void ensure(Connection connection, int version, String sql, boolean apply)
            throws SQLException {
        Matcher alter = ALTER.matcher(sql);
        if (!alter.matches()) {
            throw new IllegalStateException("Invalid common-constraint statement");
        }
        String table = alter.group(1);
        String operation = alter.group(2);
        String name = alter.group(3);
        String definition = alter.group(4);
        String actual = lookup(connection, table, name, operation, definition);
        String expected = expected(operation, definition);
        boolean modify = operation.equals("MODIFY COLUMN");
        boolean knownV001Column = version == 1
                && ((table.equals("owner_social_identity") && name.equals("provider_subject"))
                || (table.equals("payment") && name.equals("provider_payment_id")));
        boolean canApply = modify
                ? knownV001Column
                && "utf8mb4_0900_ai_ci".equals(actual)
                && "utf8mb4_0900_bin".equals(expected)
                : actual == null || actual.isBlank();

        if (apply && canApply) {
            try (Statement statement = connection.createStatement()) {
                statement.execute(sql);
            }
            actual = lookup(connection, table, name, operation, definition);
        }
        if (actual == null || !canonical(actual).equals(canonical(expected))) {
            throw new IllegalStateException("Common schema mismatch: " + table + "." + name);
        }
    }

    private static String lookup(Connection connection, String table, String name, String operation,
                                 String definition) throws SQLException {
        return switch (operation) {
            case "MODIFY COLUMN" -> {
                Matcher column = MODIFY_VARCHAR.matcher(definition);
                if (!column.matches()) {
                    throw new IllegalStateException("Unsupported column definition: " + table + "." + name);
                }

                yield value(connection, """
            SELECT COLLATION_NAME
            FROM information_schema.COLUMNS
            WHERE TABLE_SCHEMA = DATABASE()
              AND TABLE_NAME = ? AND COLUMN_NAME = ?
              AND COLUMN_TYPE = ? AND CHARACTER_SET_NAME = ?
              AND IS_NULLABLE = ?
              AND COLUMN_DEFAULT IS NULL
              AND EXTRA = '' AND COLUMN_COMMENT = ''
            """, table, name, "varchar(" + column.group(1) + ")", column.group(2),
                        "NULL".equals(column.group(4)) ? "YES" : "NO");
            }
            case "ADD COLUMN" -> value(connection, """
        SELECT GENERATION_EXPRESSION
        FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = ? AND COLUMN_NAME = ?
        """, table, name);
            case "ADD CONSTRAINT" -> definition.startsWith("UNIQUE") ? value(connection, """
                    SELECT GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX)
                    FROM information_schema.STATISTICS
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND INDEX_NAME = ? AND NON_UNIQUE = 0
                    """, table, name) : value(connection, """
                    SELECT c.CHECK_CLAUSE FROM information_schema.CHECK_CONSTRAINTS c
                    JOIN information_schema.TABLE_CONSTRAINTS t
                      ON t.CONSTRAINT_SCHEMA = c.CONSTRAINT_SCHEMA AND t.CONSTRAINT_NAME = c.CONSTRAINT_NAME
                    WHERE t.TABLE_SCHEMA = DATABASE() AND t.TABLE_NAME = ?
                      AND t.CONSTRAINT_NAME = ? AND t.ENFORCED = 'YES'
                    """, table, name);
            default -> throw new IllegalStateException("Unknown schema operation");
        };
    }

    private static String expected(String operation, String definition) {
        if (operation.equals("MODIFY COLUMN")) {
            Matcher column = MODIFY_VARCHAR.matcher(definition);
            if (column.matches()) {
                return column.group(3);
            }
        } else {
            String expression = definition.replaceFirst("\\s+VIRTUAL$", "");
            Matcher parentheses = EXPRESSION.matcher(expression);
            if (parentheses.find()) {
                return parentheses.group(1);
            }
        }
        throw new IllegalStateException("Missing constraint definition");
    }

    private static String canonical(String expression) {
        return expression.toLowerCase(java.util.Locale.ROOT)
                .replace("\\'", "'").replaceAll("_(?:utf8mb4|utf8mb3|latin1)(?=')", "").replace("else null", "")
                .replaceAll("[`\\s()]", "");
    }

    private static String value(Connection connection, String sql, String... args) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int index = 0; index < args.length; index++) {
                statement.setString(index + 1, args[index]);
            }
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getString(1) : null;
            }
        }
    }

    private record SchemaVersion(
            int version, String filename, String checksum, List<String> statements) {
    }

    private static List<SchemaVersion> findSchemaVersions()
            throws IOException, NoSuchAlgorithmException {
        var versions = new TreeMap<Integer, SchemaVersion>();
        var resolver = new PathMatchingResourcePatternResolver();

        for (Resource resource : resolver.getResources(SCRIPT_PATTERN)) {
            String filename = resource.getFilename();
            if (filename == null) {
                throw new IllegalStateException("Common schema SQL filename is missing");
            }

            Matcher matcher = VERSIONED_FILENAME.matcher(filename);
            if (!matcher.matches()) {
                throw new IllegalStateException("Invalid common schema SQL filename: " + filename);
            }

            int version = Integer.parseInt(matcher.group(1));
            if (version == 0) {
                throw new IllegalStateException("Common schema version must be positive: " + filename);
            }

            String script = resource.getContentAsString(StandardCharsets.UTF_8)
                    .replace("\r\n", "\n")
                    .replace('\r', '\n');
            String checksum = HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256")
                            .digest(script.getBytes(StandardCharsets.UTF_8)));

            List<String> statements = Arrays.stream(script.split(";"))
                    .map(String::strip)
                    .filter(statement -> !statement.isBlank())
                    .toList();
            if (statements.isEmpty()) {
                throw new IllegalStateException("Empty common schema SQL: " + filename);
            }

            SchemaVersion previous = versions.putIfAbsent(
                    version, new SchemaVersion(version, filename, checksum, statements));
            if (previous != null) {
                throw new IllegalStateException(
                        "Duplicate common schema version " + version
                                + ": " + previous.filename() + " and " + filename);
            }
        }

        if (versions.isEmpty()) {
            throw new IllegalStateException("No common schema SQL files found");
        }
        return List.copyOf(versions.values());
    }
    private record AppliedVersion(String filename, String checksum) {
    }

    private static void applyPendingVersions(
            Connection connection, List<SchemaVersion> versions) throws SQLException {
        String historyExists = value(connection, """
            SELECT 1
            FROM information_schema.TABLES
            WHERE TABLE_SCHEMA = DATABASE()
              AND TABLE_NAME = 'common_schema_history'
            """);
        if (historyExists == null) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("""
                    CREATE TABLE common_schema_history (
                        version INT NOT NULL PRIMARY KEY,
                        script_name VARCHAR(255) NOT NULL,
                        checksum CHAR(64) NOT NULL,
                        applied_at DATETIME(6) NOT NULL
                    ) ENGINE = InnoDB
                    """);
            }
        }

        var history = new TreeMap<Integer, AppliedVersion>();
        try (PreparedStatement statement = connection.prepareStatement("""
            SELECT version, script_name, checksum FROM common_schema_history
            """);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                history.put(rows.getInt("version"), new AppliedVersion(
                        rows.getString("script_name"), rows.getString("checksum")));
            }
        }

        // 적용 이력이 배포 파일 목록의 앞부분과 일치하는지 DDL 전에 확인한다.
        if (history.size() > versions.size()) {
            throw new IllegalStateException("Common schema scripts are missing from this build");
        }
        int index = 0;
        for (var entry : history.entrySet()) {
            SchemaVersion version = versions.get(index++);
            AppliedVersion applied = entry.getValue();
            if (entry.getKey() != version.version()
                    || !applied.filename().equals(version.filename())
                    || !applied.checksum().equals(version.checksum())) {
                throw new IllegalStateException(
                        "Common schema history does not match version " + version.version()
                                + ": " + version.filename());
            }
        }

        for (SchemaVersion version : versions) {
            boolean pending = !history.containsKey(version.version());
            try {
                for (String sql : version.statements()) {
                    ensure(connection, version.version(), sql, pending);
                }
                if (pending) {
                    try (PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO common_schema_history
                            (version, script_name, checksum, applied_at)
                        VALUES (?, ?, ?, UTC_TIMESTAMP(6))
                        """)) {
                        statement.setInt(1, version.version());
                        statement.setString(2, version.filename());
                        statement.setString(3, version.checksum());
                        statement.executeUpdate();
                    }
                }
            } catch (SQLException | IllegalStateException failure) {
                throw new IllegalStateException(
                        "Common schema version failed: " + version.filename(), failure);
            }
        }
    }
}
