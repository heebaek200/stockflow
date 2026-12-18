package com.stockflow.stockflow._core.config;


import java.util.Map;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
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
    private static final Pattern GENERATED_COLUMN = Pattern.compile(
            "([A-Za-z]+(?:\\(\\d+(?:\\s*,\\s*\\d+)?\\))?(?:\\s+UNSIGNED)?)"
                    + "(?:\\s+CHARACTER SET\\s+(\\w+))?(?:\\s+COLLATE\\s+(\\w+))?"
                    + "\\s+GENERATED ALWAYS AS\\s*\\((.+)\\)\\s+(VIRTUAL|STORED)",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern CONSTRAINT = Pattern.compile("(UNIQUE|CHECK)\\s*\\((.+)\\)", Pattern.DOTALL);
    private static final Pattern INDEX_PART = Pattern.compile("\\w+(?:\\(\\d+\\))?");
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
            PortOneSchema.withSchemaLock(connection, () -> {
                if (persistentApply) {
                    applyPendingVersions(connection, versions);
                } else {
                    for (SchemaVersion version : versions) {
                        for (String sql : version.statements()) {
                            ensure(connection, version.version(), sql, apply);
                        }
                    }
                }
                if (apply) {
                    PortOneSchema.expand(connection);
                    if (!persistentApply) {
                        PortOneSchema.contract(connection);
                    }
                }
                PortOneSchema.verify(connection);
            });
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
        // 원본 V001은 이력 검증에 남기고, 전환된 DB에서는 새 CHECK가 해당 규칙을 대체한다.
        if (version == 1 && PortOneSchema.isReplacedPaymentCheck(connection, table, name)) {
            return;
        }
        DefinitionMatch match = compareDefinition(connection, table, name, operation, definition);
        boolean modify = operation.equals("MODIFY COLUMN");
        boolean knownV001Column = version == 1
                && ((table.equals("owner_social_identity") && name.equals("provider_subject"))
                || (table.equals("payment") && name.equals("provider_payment_id")));
        boolean canApply = modify
                ? knownV001Column
                && "utf8mb4_0900_ai_ci".equals(match.actual())
                && "utf8mb4_0900_bin".equals(match.expected())
                : match.actual() == null;

        if (apply && canApply) {
            try (Statement statement = connection.createStatement()) {
                statement.execute(sql);
            }
            match = compareDefinition(connection, table, name, operation, definition);
        }
        if (match.actual() == null || !match.actual().equals(match.expected())) {
            throw new IllegalStateException("Common schema mismatch: " + table + "." + name);
        }
    }

    private record DefinitionMatch(Object actual, Object expected) {
    }

    /** 지정한 제약의 실제 정의가 기대값과 같은지 검증한다. */
    static boolean matchesConstraint(Connection connection, String table, String name, String definition)
            throws SQLException {
        DefinitionMatch match = compareConstraint(connection, table, name, definition);
        return match.expected().equals(match.actual());
    }

    private static DefinitionMatch compareDefinition(Connection connection, String table, String name,
                                                     String operation, String definition) throws SQLException {
        return switch (operation) {
            case "MODIFY COLUMN" -> compareCollation(connection, table, name, definition);
            case "ADD COLUMN" -> compareGeneratedColumn(connection, table, name, definition);
            case "ADD CONSTRAINT" -> compareConstraint(connection, table, name, definition);
            default -> throw new IllegalStateException("Unknown schema operation");
        };
    }

    private static DefinitionMatch compareCollation(Connection connection, String table, String name,
                                                    String definition) throws SQLException {
        Matcher column = MODIFY_VARCHAR.matcher(definition);
        if (!column.matches()) {
            throw new IllegalStateException("Unsupported column definition: " + table + "." + name);
        }
        String actual = value(connection, """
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
        return new DefinitionMatch(actual, column.group(3));
    }

    private record GeneratedColumn(String type, String collation, String storage, String expression) {
    }

    private static DefinitionMatch compareGeneratedColumn(Connection connection, String table, String name,
                                                          String definition) throws SQLException {
        Matcher declared = GENERATED_COLUMN.matcher(definition);
        if (!declared.matches()) {
            throw new IllegalStateException("Unsupported generated column definition: " + table + "." + name);
        }
        String expectedType = declared.group(1).toLowerCase(Locale.ROOT)
                .replaceAll("\\s*,\\s*", ",").replaceAll("\\s+", " ");
        String expectedExpression = SchemaExpression.normalize(declared.group(4));
        String expectedStorage = declared.group(5).toUpperCase(Locale.ROOT) + " GENERATED";
        String declaredCollation = declared.group(3);
        if (declaredCollation == null && declared.group(2) != null) {
            declaredCollation = value(connection, """
                    SELECT DEFAULT_COLLATE_NAME FROM information_schema.CHARACTER_SETS
                    WHERE CHARACTER_SET_NAME = ?
                    """, declared.group(2));
        }

        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT c.COLUMN_TYPE, c.COLLATION_NAME, c.EXTRA, c.GENERATION_EXPRESSION, t.TABLE_COLLATION
                FROM information_schema.COLUMNS c
                JOIN information_schema.TABLES t
                  ON t.TABLE_SCHEMA = c.TABLE_SCHEMA AND t.TABLE_NAME = c.TABLE_NAME
                WHERE c.TABLE_SCHEMA = DATABASE() AND c.TABLE_NAME = ? AND c.COLUMN_NAME = ?
                """)) {
            statement.setString(1, table);
            statement.setString(2, name);
            try (ResultSet columns = statement.executeQuery()) {
                if (!columns.next()) {
                    return new DefinitionMatch(null, null);
                }
                String actualCollation = columns.getString("COLLATION_NAME");
                String expectedCollation = declaredCollation;
                if (expectedCollation == null && actualCollation != null) {
                    expectedCollation = columns.getString("TABLE_COLLATION");
                }
                String actualExpression = columns.getString("GENERATION_EXPRESSION");
                GeneratedColumn actual = new GeneratedColumn(
                        columns.getString("COLUMN_TYPE"), actualCollation, columns.getString("EXTRA"),
                        actualExpression == null || actualExpression.isBlank()
                                ? "" : SchemaExpression.normalize(actualExpression));
                return new DefinitionMatch(actual,
                        new GeneratedColumn(expectedType, expectedCollation, expectedStorage, expectedExpression));
            }
        }
    }

    private static DefinitionMatch compareConstraint(Connection connection, String table, String name,
                                                      String definition) throws SQLException {
        Matcher constraint = CONSTRAINT.matcher(definition);
        if (!constraint.matches()) {
            throw new IllegalStateException("Unsupported constraint definition: " + table + "." + name);
        }
        if ("UNIQUE".equals(constraint.group(1))) {
            return compareUniqueIndex(connection, table, name, constraint.group(2));
        }

        String expected = SchemaExpression.normalize(constraint.group(2));
        String actual = value(connection, """
                SELECT CASE WHEN t.CONSTRAINT_TYPE = 'CHECK' AND t.ENFORCED = 'YES'
                            THEN c.CHECK_CLAUSE ELSE '' END
                FROM information_schema.TABLE_CONSTRAINTS t
                LEFT JOIN information_schema.CHECK_CONSTRAINTS c
                  ON t.CONSTRAINT_SCHEMA = c.CONSTRAINT_SCHEMA AND t.CONSTRAINT_NAME = c.CONSTRAINT_NAME
                WHERE t.TABLE_SCHEMA = DATABASE() AND t.TABLE_NAME = ? AND t.CONSTRAINT_NAME = ?
                """, table, name);
        return new DefinitionMatch(
                actual == null || actual.isEmpty() ? actual : SchemaExpression.normalize(actual), expected);
    }

    private record IndexPart(String column, Integer prefixLength, boolean unique) {
    }

    private static DefinitionMatch compareUniqueIndex(Connection connection, String table, String name,
                                                       String definition) throws SQLException {
        List<IndexPart> expected = new ArrayList<>();
        for (String entry : definition.split(",", -1)) {
            String part = entry.strip().toLowerCase(Locale.ROOT);
            if (!INDEX_PART.matcher(part).matches()) {
                throw new IllegalStateException("Unsupported index part: " + part);
            }
            int open = part.indexOf('(');
            expected.add(open < 0 ? new IndexPart(part, null, true)
                    : new IndexPart(part.substring(0, open),
                            Integer.valueOf(part.substring(open + 1, part.length() - 1)), true));
        }

        List<IndexPart> actual = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT COLUMN_NAME, SUB_PART, NON_UNIQUE
                FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND INDEX_NAME = ?
                ORDER BY SEQ_IN_INDEX
                """)) {
            statement.setString(1, table);
            statement.setString(2, name);
            try (ResultSet parts = statement.executeQuery()) {
                while (parts.next()) {
                    String column = parts.getString("COLUMN_NAME");
                    Number prefix = (Number) parts.getObject("SUB_PART");
                    actual.add(new IndexPart(column == null ? null : column.toLowerCase(Locale.ROOT),
                            prefix == null ? null : prefix.intValue(), parts.getInt("NON_UNIQUE") == 0));
                }
            }
        }
        return new DefinitionMatch(actual.isEmpty() ? null : actual, expected);
    }

    /** 공통 제약 SQL의 표현식을 연산자 우선순위에 따라 비교한다. */
    private static final class SchemaExpression {
        // RDS는 동일한 ASCII 업무 코드를 latin1 문자열 리터럴로 표시할 수 있다.
        private static final String ASCII_CODE = "[A-Za-z0-9_]+";
        private static final Pattern TOKEN = Pattern.compile(
                "\\s*(?:(?:_utf8mb4|_latin1(?='" + ASCII_CODE + "'))?('(?:''|\\\\.|[^'\\\\])*')"
                        + "|(?:_utf8mb4|_latin1(?=\\\\'" + ASCII_CODE + "\\\\'))\\\\'([^'\\\\]*)\\\\'"
                        + "|(\\x60\\w+\\x60|[A-Za-z_]\\w*|[0-9]+(?:\\.[0-9]+)?|<>|!=|<=|>=|[(),=<>+*/%-]))");
        private final List<String> tokens;
        private int position;

        private SchemaExpression(List<String> tokens) {
            this.tokens = tokens;
        }

        private static String normalize(String input) {
            String expression = input.strip();
            List<String> tokens = new ArrayList<>();
            Matcher matcher = TOKEN.matcher(expression);
            int offset = 0;
            while (offset < expression.length()) {
                if (!matcher.region(offset, expression.length()).lookingAt()) {
                    throw new IllegalStateException("Unsupported schema expression near: " + expression.substring(offset));
                }
                if (matcher.group(1) != null) {
                    tokens.add(matcher.group(1));
                } else if (matcher.group(2) != null) {
                    tokens.add("'" + matcher.group(2) + "'");
                } else {
                    String token = matcher.group(3).toLowerCase(Locale.ROOT);
                    tokens.add(token.charAt(0) == 0x60 ? token.substring(1, token.length() - 1) : token);
                }
                offset = matcher.end();
            }

            SchemaExpression parser = new SchemaExpression(tokens);
            String result = parser.read(1);
            if (!parser.peek().isEmpty()) {
                throw new IllegalStateException("Unexpected schema expression token: " + parser.peek());
            }
            return result;
        }

        private String read(int minimum) {
            String left = primary();
            while (precedence(peek()) >= minimum) {
                String operator = next();
                int tighter = precedence(operator) + 1;
                left = switch (operator) {
                    case "is" -> {
                        boolean negative = take("not");
                        require("null");
                        yield expression(negative ? "is-not-null" : "is-null", left);
                    }
                    case "in", "not" -> {
                        if ("not".equals(operator)) {
                            require("in");
                        }
                        require("(");
                        yield expression("not".equals(operator) ? "not-in" : "in", left, arguments());
                    }
                    case "between" -> {
                        String lower = read(tighter);
                        require("and");
                        yield expression("between", left, lower, read(tighter));
                    }
                    default -> expression("!=".equals(operator) ? "<>" : operator, left, read(tighter));
                };
            }
            return left;
        }

        private String primary() {
            String token = next();
            return switch (token) {
                case "(" -> {
                    String nested = read(1);
                    require(")");
                    yield nested;
                }
                case "case" -> readCase();
                case "not" -> expression("not", read(3));
                case "-", "+" -> expression("unary" + token, primary());
                default -> {
                    if (!token.startsWith("'") && !token.matches("[a-z_]\\w*|\\d+(?:\\.\\d+)?")) {
                        throw new IllegalStateException("Unsupported schema expression operand: " + token);
                    }
                    yield take("(") ? expression("call", token, arguments()) : token;
                }
            };
        }

        private String readCase() {
            List<String> clauses = new ArrayList<>();
            require("when");
            do {
                String condition = read(1);
                require("then");
                clauses.add(expression("when", condition, read(1)));
            } while (take("when"));
            clauses.add(expression("else", take("else") ? read(1) : "null"));
            require("end");
            return expression("case", clauses.toArray(String[]::new));
        }

        private String arguments() {
            List<String> arguments = new ArrayList<>();
            if (!take(")")) {
                do {
                    arguments.add(read(1));
                } while (take(","));
                require(")");
            }
            return expression("arguments", arguments.toArray(String[]::new));
        }

        private String peek() {
            return position < tokens.size() ? tokens.get(position) : "";
        }

        private String next() {
            String token = peek();
            if (token.isEmpty()) {
                throw new IllegalStateException("Incomplete schema expression");
            }
            position++;
            return token;
        }

        private boolean take(String token) {
            if (token.equals(peek())) {
                position++;
                return true;
            }
            return false;
        }

        private void require(String token) {
            if (!take(token)) {
                throw new IllegalStateException("Expected '" + token + "' in schema expression, found: " + peek());
            }
        }

        private static int precedence(String operator) {
            return switch (operator) {
                case "or" -> 1;
                case "and" -> 2;
                case "between" -> 4;
                case "=", "<>", "!=", "<", ">", "<=", ">=", "is", "in", "not" -> 5;
                case "+", "-" -> 6;
                case "*", "/", "%" -> 7;
                default -> 0;
            };
        }

        private static String expression(String operator, String... operands) {
            return "(" + operator + " " + String.join(" ", operands) + ")";
        }
    }

    static String value(Connection connection, String sql, String... args) throws SQLException {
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
        Map<Integer, SchemaVersion> versions = new TreeMap<>();
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();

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

        Map<Integer, AppliedVersion> history = new TreeMap<>();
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
        for (Map.Entry<Integer, AppliedVersion> entry : history.entrySet()) {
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
