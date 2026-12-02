package com.stockflow.stockflow._core.config;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.DependsOn;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Applies or checks MySQL constraints that are outside Hibernate's schema management. */
@Component
@DependsOn("entityManagerFactory")
public class CommonSchema implements InitializingBean {
    private static final Pattern ALTER = Pattern.compile(
            "ALTER TABLE (\\w+)\\s+(ADD COLUMN|MODIFY COLUMN|ADD CONSTRAINT) (\\w+)\\s+(.*)",
            Pattern.DOTALL);
    private static final Pattern COLLATION = Pattern.compile("COLLATE (\\w+)");
    private static final Pattern EXPRESSION = Pattern.compile("(?:AS|UNIQUE|CHECK)\\s*\\((.+)\\)$", Pattern.DOTALL);
    private static final String SCRIPT = "db/constraints/V001__common_constraints.sql";
    private final JdbcTemplate jdbc;
    private final Environment environment;

    public CommonSchema(JdbcTemplate jdbc, Environment environment) {
        this.jdbc = jdbc;
        this.environment = environment;
    }

    /** Gates application startup on the same common constraints in every profile. */
    @Override
    public void afterPropertiesSet() throws Exception {
        List<String> statements = Arrays.stream(new ClassPathResource(SCRIPT)
                .getContentAsString(StandardCharsets.UTF_8).split(";")).map(String::strip)
                .filter(statement -> !statement.isBlank()).toList();
        boolean apply = environment.matchesProfiles("local", "ci", "dev");
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            String lock = "stockflow-schema:" + connection.getCatalog();
            if (!"1".equals(value(connection, "SELECT GET_LOCK(?, 30)", lock))) {
                throw new IllegalStateException("Unable to acquire the schema startup lock");
            }
            try {
                for (String statement : statements) {
                    ensure(connection, statement, apply);
                }
            } finally {
                value(connection, "SELECT RELEASE_LOCK(?)", lock);
            }
            return null;
        });
    }

    private static void ensure(Connection connection, String sql, boolean apply) throws SQLException {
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
        boolean missing = actual == null || actual.isBlank();
        if (apply && (missing || (operation.equals("MODIFY COLUMN") && !actual.equals(expected)))) {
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
            case "ADD COLUMN", "MODIFY COLUMN" -> {
                String column = operation.equals("ADD COLUMN") ? "GENERATION_EXPRESSION" : "COLLATION_NAME";
                yield value(connection, "SELECT " + column + " FROM information_schema.COLUMNS "
                        + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?", table, name);
            }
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
            Matcher collation = COLLATION.matcher(definition);
            if (collation.find()) {
                return collation.group(1);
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
}
