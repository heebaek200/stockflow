package com.stockflow.stockflow.translation.service;

import com.stockflow.stockflow.translation.config.TranslationSettings;
import com.stockflow.stockflow.translation.service.TranslationSourceReader.Source;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.*;
import tools.jackson.databind.json.JsonMapper;

/** 서버 관리 승인 목록만 신뢰한다. 파일 누락·변경·불일치는 외부 전송을 허용하지 않는다. */
@Component
public class TranslationApproval {
    static final Pattern RESTRICTED=Pattern.compile("(?:\\b\\d{2,3}[- .]?\\d{3,4}[- .]?\\d{4}\\b|[\\w.+-]+@[\\w.-]+\\.[a-z]{2,}|Bearer\\s+\\S+|AIza[\\w-]+|-----BEGIN|\\beyJ[\\w-]+\\.[\\w-]+\\.[\\w-]+)",Pattern.CASE_INSENSITIVE);
    private final TranslationSettings settings;
    private final ObjectMapper json=JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    public TranslationApproval(TranslationSettings settings) { this.settings=settings; }
    public Optional<List<String>> protectedValues(Source source) {
        if(settings.approvalFile()==null || settings.approvalFile().isBlank() || RESTRICTED.matcher(source.text()).find()) return Optional.empty();
        try {
            var document=json.readTree(Files.readString(Path.of(settings.approvalFile()),StandardCharsets.UTF_8));
            if(!document.path("scope").asText().equals("APPROVED_SYNTHETIC_OR_DEMO_ONLY")
                    || document.path("evidenceReference").asText().isBlank() || !document.path("records").isArray()) return Optional.empty();
            var target=source.target();
            List<JsonNode> matches=new ArrayList<>();
            for(var record:document.path("records")) {
                if(record.path("resourceType").asText().equals(target.type().name()) && record.path("resourceId").isIntegralNumber()
                        && record.path("resourceId").asLong()==target.id() && record.path("sourceVersion").isIntegralNumber()
                        && record.path("sourceVersion").asLong()==target.version() && record.path("field").asText().equals(source.field())) matches.add(record);
            }
            if(matches.size()!=1) return Optional.empty();
            var entry=matches.getFirst();
            if(!entry.path("sha256").asText().equals(fingerprint(source.text())) || !entry.path("protectedValues").isArray()) return Optional.empty();
            List<String> values=new ArrayList<>();
            for(var value:entry.path("protectedValues")) {
                if(!value.isString() || value.asText().isBlank() || !source.text().contains(value.asText())) return Optional.empty();
                values.add(value.asText());
            }
            return Optional.of(List.copyOf(values));
        } catch(Exception unavailable) { return Optional.empty(); }
    }
    public static String fingerprint(String text) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))); }
        catch(Exception impossible) { throw new IllegalStateException("원문 지문을 계산할 수 없습니다."); }
    }
}
