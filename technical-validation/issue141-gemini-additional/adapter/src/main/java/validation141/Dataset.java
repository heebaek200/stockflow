package validation141;

import java.nio.file.Path;
import java.util.*;
import tools.jackson.databind.JsonNode;
import static validation141.Support.*;

final class Dataset {
    record Input(String key, String field, String text, List<String> protectedValues) {}
    record Request(String caseId, String language, String mode, List<Input> items) {}
    private static final Map<String, Set<String>> FIELDS = Map.of(
            "ownerPost", Set.of("title", "content"), "handoverPost", Set.of("title", "content"),
            "ownerComment", Set.of("content"), "handoverComment", Set.of("content"), "item", Set.of("name"));
    static List<Request> load(Path directory) {
        JsonNode dataset = read(directory.resolve("synthetic-dataset.json"));
        JsonNode manifest = read(directory.resolve("candidate-manifest.json"));
        JsonNode plan = read(directory.resolve("call-plan.json"));
        require(dataset.path("actualUserData").isBoolean() && !dataset.path("actualUserData").asBoolean(), "SOURCE_NOT_SYNTHETIC");
        require(text(manifest,"scope").equals("FREE_TIER_SYNTHETIC_VALIDATION_ONLY"), "MANIFEST_SCOPE");
        require(number(plan,"plannedInitialCalls") == 21 && number(plan,"maximumExternalAttempts") == 30
                && number(plan,"automaticRetries") == 0, "PLAN_CHANGED");
        Map<String, JsonNode> approvals = new HashMap<>();
        for (JsonNode entry : manifest.path("records")) require(approvals.put(text(entry,"id"), entry) == null, "DUPLICATE_SOURCE");
        Map<String, JsonNode> records = new HashMap<>();
        for (JsonNode record : dataset.path("records")) {
            String id = text(record,"id"), type = text(record,"type");
            JsonNode approval = approvals.get(id);
            require(approval != null && FIELDS.containsKey(type), "SOURCE_DENIED");
            require(text(approval,"sha256").equals(sha(JSON.writeValueAsString(record))), "SOURCE_CHANGED");
            require(number(record,"sourceVersion") > 0, "INVALID_VERSION");
            keys(record.path("fields"), FIELDS.get(type));
            Set<String> fields = new HashSet<>();
            for (JsonNode field : approval.path("fields")) fields.add(field.asText());
            require(fields.equals(FIELDS.get(type)), "FIELD_DENIED");
            record.path("fields").properties().forEach(entry -> {
                require(entry.getValue().isTextual() && !entry.getValue().asText().isBlank()
                        && !RESTRICTED.matcher(entry.getValue().asText()).find(), "CONTENT_DENIED");
            });
            require(records.put(id, record) == null, "DUPLICATE_SOURCE");
        }
        require(records.size() == approvals.size(), "MANIFEST_MISMATCH");
        List<Request> requests = new ArrayList<>();
        for (JsonNode batch : plan.path("batches")) {
            String language = text(batch,"language"), mode = text(batch,"mode");
            require(Set.of("en","ja","zh-CN").contains(language) && number(batch,"calls") == 1, "PLAN_CHANGED");
            List<Input> items = new ArrayList<>();
            if (mode.equals("individual")) add(items, records.get(text(batch,"record")), text(batch,"field"));
            else {
                require(Set.of("post-title-content","mixed-batch","list-20-titles").contains(mode), "INVALID_MODE");
                for (JsonNode id : batch.path("records")) {
                    JsonNode record = records.get(id.asText());
                    require(record != null, "SOURCE_DENIED");
                    if (mode.equals("list-20-titles")) add(items, record, "title");
                    else for (String field : FIELDS.get(text(record,"type")).stream().sorted().toList()) add(items, record, field);
                }
            }
            require(!items.isEmpty() && (!mode.equals("list-20-titles") || items.size() == 20), "INVALID_BATCH");
            requests.add(new Request("case-" + (requests.size()+1), language, mode, List.copyOf(items)));
        }
        require(requests.size() == 21, "PLAN_CHANGED");
        for (String language : List.of("en","ja","zh-CN"))
            require(requests.stream().filter(x -> x.language().equals(language)).count() == 7, "PLAN_CHANGED");
        return List.copyOf(requests);
    }
    private static void add(List<Input> items, JsonNode record, String field) {
        require(record != null && FIELDS.get(text(record,"type")).contains(field), "FIELD_DENIED");
        String source = text(record.path("fields"),field);
        List<String> protectedValues = new ArrayList<>();
        for (JsonNode value : record.path("protected")) if (source.contains(value.asText())) protectedValues.add(value.asText());
        items.add(new Input("i"+items.size(), field, source, List.copyOf(protectedValues)));
    }
    static Map<String,String> validate(Request request, String content) {
        try {
            JsonNode root = JSON.readTree(content);
            keys(root, Set.of("items"),"RESPONSE_ROOT_KEYS_MISMATCH");
            require(root.path("items").isArray() && root.path("items").size() == request.items().size(), "ITEM_COUNT_MISMATCH");
            Map<String, Input> expected = new HashMap<>();
            request.items().forEach(item -> expected.put(item.key(), item));
            Map<String,String> result = new LinkedHashMap<>();
            for (JsonNode output : root.path("items")) {
                keys(output, Set.of("key","field","text"),"RESPONSE_ITEM_KEYS_MISMATCH");
                String key = text(output,"key"), field = text(output,"field"), translated = text(output,"text");
                Input input = expected.get(key);
                require(input != null && input.field().equals(field) && result.put(key,translated) == null, "ITEM_MAPPING_MISMATCH");
                require(translated.length() <= 40000 && !RESTRICTED.matcher(translated).find(), "INVALID_TRANSLATION");
                require(input.protectedValues().stream().allMatch(translated::contains)
                        && numbers(input.text()).equals(numbers(translated)), "PROTECTED_VALUE_CHANGED");
            }
            return result;
        } catch (Blocked error) { throw error; }
        catch (Exception ignored) { throw new Blocked("INVALID_RESPONSE"); }
    }
}
