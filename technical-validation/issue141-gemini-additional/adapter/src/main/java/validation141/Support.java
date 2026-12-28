package validation141;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Pattern;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.*;
import tools.jackson.databind.json.JsonMapper;

final class Support {
    static final ObjectMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    static final Pattern RESTRICTED = Pattern.compile(
            "(?:\\b\\d{2,3}[- .]?\\d{3,4}[- .]?\\d{4}\\b|[\\w.+-]+@[\\w.-]+\\.[a-z]{2,}|Bearer\\s+\\S+|AIza[\\w-]+|-----BEGIN|\\beyJ[\\w-]+\\.[\\w-]+\\.[\\w-]+)", Pattern.CASE_INSENSITIVE);
    static final Pattern NUMBERS = Pattern.compile("[0-9]+(?:[.,-][0-9]+)*%?");
    static final class Blocked extends RuntimeException {
        final String code;
        final Map<String,Object> details;
        Blocked(String code) { this(code,null,Map.of()); }
        Blocked(String code,Throwable cause) { this(code,cause,Map.of()); }
        Blocked(String code,Map<String,Object> details) { this(code,null,details); }
        private Blocked(String code,Throwable cause,Map<String,Object> details) {
            super(code,cause,false,true); this.code=code; this.details=Map.copyOf(details);
        }
    }
    static void require(boolean value, String code) { if (!value) throw new Blocked(code); }
    static String sha(byte[] value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value)); }
        catch (Exception ignored) { throw new Blocked("HASH_FAILED"); }
    }
    static String sha(String value) { return sha(value.getBytes(StandardCharsets.UTF_8)); }
    static String fileHash(Path path) {
        try { return sha(Files.readAllBytes(path)); }
        catch (Exception ignored) { throw new Blocked("INPUT_FILE_UNAVAILABLE"); }
    }
    static JsonNode read(Path path) {
        try { return JSON.readTree(Files.readString(path)); }
        catch (Exception ignored) { throw new Blocked("INVALID_LOCAL_JSON"); }
    }
    static String text(JsonNode node, String name) {
        JsonNode value = node.get(name);
        require(value != null && value.isTextual() && !value.asText().isBlank(), "INVALID_FIELD");
        return value.asText();
    }
    static long number(JsonNode node, String name) {
        JsonNode value = node.get(name);
        require(value != null && value.isIntegralNumber() && value.canConvertToLong() && value.asLong() >= 0, "INVALID_NUMBER");
        return value.asLong();
    }
    static void keys(JsonNode node, Set<String> expected) {
        keys(node,expected,"INVALID_KEYS");
    }
    /** 허용된 필드명과 불일치 개수만 기록한다. 응답의 임의 필드명·값은 기록하지 않는다. */
    static void keys(JsonNode node,Set<String> expected,String code) {
        require(node != null && node.isObject(), "INVALID_OBJECT");
        Set<String> actual = new HashSet<>();
        node.properties().forEach(entry -> actual.add(entry.getKey()));
        if(!actual.equals(expected)) {
            throw new Blocked(code,Map.of(
                    "missingExpectedKeys",expected.stream().filter(key->!actual.contains(key)).sorted().toList(),
                    "unexpectedKeyCount",actual.stream().filter(key->!expected.contains(key)).count()));
        }
    }
    static void write(Path path, Object value) {
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, JSON.writeValueAsString(value) + "\n", StandardOpenOption.CREATE_NEW);
        } catch (Exception ignored) { throw new Blocked("EVIDENCE_WRITE_FAILED"); }
    }
    static void append(Path path, Object value) {
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, JSON.writeValueAsString(value) + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception ignored) { throw new Blocked("METRICS_WRITE_FAILED"); }
    }
    static List<String> numbers(String value) {
        return NUMBERS.matcher(value).results().map(x -> x.group()).sorted().toList();
    }
}
