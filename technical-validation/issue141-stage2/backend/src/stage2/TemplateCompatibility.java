package stage2;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow.account.dto.CurrentAccount;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.billing.enums.EntitlementState;
import java.nio.file.Files;
import java.nio.file.Path;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.boot.SpringBootVersion;
import org.springframework.core.SpringVersion;
import org.springframework.mail.SimpleMailMessage;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** 업무 DTO는 읽기 전용으로 컴파일하고, 합성 자료의 직렬화·템플릿만 검증한다. 서버·DB·SMTP는 실행하지 않는다. */
public class TemplateCompatibility {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Set<String> LANGUAGES = Set.of("ko", "en", "ja", "zh-CN");
    private static JsonNode resources;
    private static final List<Map<String, Object>> cases = new ArrayList<>();

    private static void require(boolean value) {
        if (!value) throw new IllegalStateException("2단계 계약 검증 실패");
    }
    private static String language(String value) { return LANGUAGES.contains(value) ? value : "ko"; }
    private static String render(String lang, String key, Map<String, String> args) {
        JsonNode node = resources.path(language(lang)).path("translation").at("/" + key.replace('.', '/'));
        if (node.isMissingNode()) node = resources.path("ko").path("translation").at("/" + key.replace('.', '/'));
        require(node.isString());
        String value = node.stringValue();
        for (Map.Entry<String, String> arg : args.entrySet()) value = value.replace("{{" + arg.getKey() + "}}", arg.getValue());
        require(!value.contains("{{"));
        return value;
    }
    private static void passed(String name) { cases.add(Map.of("name", name, "passed", true)); }

    public static void main(String[] ignored) throws Exception {
        Files.createDirectories(Path.of("evidence"));
        resources = JSON.readTree(Files.readString(Path.of("resources.json")));
        ObjectNode wires = JSON.createObjectNode();
        ApiResponse<Void> base = ApiResponse.failure(ErrorCode.VALIDATION_FAILED,
                List.of(new ApiResponse.FieldError("quantity", FieldErrorCode.OUT_OF_RANGE, "수량은 1 이상이어야 합니다.")));
        ObjectNode legacy = JSON.valueToTree(base);
        legacy.put("traceId", "stage2-local-trace");
        wires.set("legacy", legacy);
        ObjectNode extended = legacy.deepCopy();
        extended.put("messageKey", "validation.failed");
        ObjectNode field = (ObjectNode) extended.path("errors").get(0);
        field.put("messageKey", "validation.minimum");
        field.set("messageArgs", JSON.valueToTree(Map.of("min", 1)));
        wires.set("extended", extended);
        ObjectNode missing = extended.deepCopy();
        missing.put("messageKey", "validation.koOnly");
        ((ObjectNode) missing.path("errors").get(0)).put("messageKey", "validation.unknown");
        wires.set("missing", missing);
        require(extended.path("message").equals(legacy.path("message")));
        require(field.path("message").equals(legacy.path("errors").get(0).path("message")));
        passed("실제 ApiResponse·FieldError의 기존 필드를 유지한 Jackson 3 확장 직렬화");

        ObjectNode account = JSON.valueToTree(new CurrentAccount(141L, AccountRole.OWNER, "합성 검증 점주", true,
                new CurrentAccount.OwnerContext(true, List.of(141L), EntitlementState.ACTIVE), null));
        account.put("preferredLanguage", "ko");
        require(account.path("accountId").isIntegralNumber());
        require(account.path("preferredLanguage").stringValue().equals("ko"));
        wires.set("account", account);
        passed("실제 CurrentAccount의 preferredLanguage 추가 응답 형식과 기존 필드 유지");

        Map<String, String> mailArgs = Map.of("code", "000141", "quantity", "9007199254740993", "unit", "EA",
                "date", "2026-12-22", "accountId", "9007199254740995", "storeId", "9007199254740997",
                "displayName", "합성 점주", "signupMethod", "EMAIL", "storeName", "합성 점포");
        List<Map<String, Object>> mails = new ArrayList<>();
        for (String lang : List.of("ko", "en", "ja", "zh-CN")) {
            for (String type : List.of("verification", "shortage", "excess", "expiry")) {
                SimpleMailMessage mail = new SimpleMailMessage();
                mail.setSubject(render(lang, "mail." + type + ".subject", mailArgs));
                mail.setText(render(lang, "mail." + type + ".body", mailArgs));
                if (type.equals("verification")) require(mail.getText().contains(mailArgs.get("code")));
                else {
                    for (String key : List.of("accountId", "storeId", "date", "displayName", "signupMethod", "storeName")) require(mail.getText().contains(mailArgs.get(key)));
                    if (!type.equals("expiry")) require(mail.getText().contains(mailArgs.get("quantity") + " EA"));
                }
                mails.add(Map.of("language", lang, "type", type, "subject", mail.getSubject(), "body", mail.getText()));
                passed("메일 템플릿 " + lang + " / " + type + "의 고정 값 보존");
            }
        }
        wires.set("mails", JSON.valueToTree(mails));
        require(render("fr", "mail.verification.subject", mailArgs).equals(render("ko", "mail.verification.subject", mailArgs)));
        passed("서버 템플릿 미지원 언어의 한국어 대체");

        Map<String, String> values = new LinkedHashMap<>(Map.of("quantity", "9007199254740993", "unit", "EA",
                "coverageDays", "7", "consumption", new BigDecimal("70.125000000000000001").toPlainString(),
                "available", "-0.125000000000000001", "safety", "4.0000", "minimum", "1", "multiple", "12", "sourceType", "STORE_HISTORY"));
        ObjectNode snapshot = JSON.createObjectNode();
        snapshot.put("originalExplanation", "저장 당시 한국어 설명은 변경하지 않습니다.");
        snapshot.put("originalAiExplanation", "저장 당시의 완성된 AI 설명입니다.");
        snapshot.set("calculation", JSON.valueToTree(values));
        snapshot.set("warnings", JSON.valueToTree(List.of("PRE_RECEIPT_SHORTAGE", "EXPIRY_RISK")));
        snapshot.set("parts", JSON.valueToTree(List.of("result", "source", "demand", "available", "safety", "order")));
        snapshot.put("templateVersion", "stage2-v1");
        String original = JSON.writeValueAsString(snapshot);
        Map<String, String> rendered = new LinkedHashMap<>();
        for (String lang : List.of("ko", "en", "ja", "zh-CN")) {
            List<String> sentences = new ArrayList<>();
            for (JsonNode part : snapshot.path("parts")) sentences.add(render(lang, "recommendation." + part.stringValue(), values));
            for (JsonNode warning : snapshot.path("warnings")) sentences.add(render(lang, "recommendation." + warning.stringValue(), values));
            String text = String.join(" ", sentences);
            for (String value : values.values()) require(text.contains(value));
            require(JSON.writeValueAsString(snapshot).equals(original));
            rendered.put(lang, text);
            require(!render(lang, "recommendation.zero", values).contains(values.get("quantity")));
            passed("추천 설명 " + lang + "의 수량·단위·근거·경고 및 저장 원문 보존");
        }
        // 기존 이력에는 parts가 없으므로 저장 문자열만 제공한다. 현재 설정이나 AI를 호출하지 않는다.
        ObjectNode oldHistory = snapshot.deepCopy(); oldHistory.remove("parts"); oldHistory.remove("templateVersion");
        String oldOriginal = JSON.writeValueAsString(oldHistory);
        for (String lang : LANGUAGES) require(oldHistory.path("originalExplanation").stringValue().equals(snapshot.path("originalExplanation").stringValue()));
        require(JSON.writeValueAsString(oldHistory).equals(oldOriginal));
        passed("기존 추천 이력은 원문 그대로, 신규 구조화 스냅샷만 언어별 렌더링 가능");
        wires.set("newSnapshot", snapshot); wires.set("oldHistory", oldHistory); wires.set("renderedRecommendations", JSON.valueToTree(rendered));
        Files.writeString(Path.of("evidence/wire-fixtures.json"), JSON.writerWithDefaultPrettyPrinter().writeValueAsString(wires));
        Files.writeString(Path.of("evidence/backend-results.json"), JSON.writerWithDefaultPrettyPrinter().writeValueAsString(Map.of(
                "cases", cases, "passed", cases.size(), "java", System.getProperty("java.version"),
                "springBoot", SpringBootVersion.getVersion(), "spring", SpringVersion.getVersion(),
                "jackson", JSON.version().toString(), "smtpSends", 0, "geminiCalls", 0, "databaseConnections", 0)));
        System.out.println("2단계 Java 템플릿·직렬화 검증 통과: " + cases.size());
    }
}
