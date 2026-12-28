package com.stockflow.stockflow.translation.service;

import com.stockflow.stockflow.translation.provider.TranslationProvider.*;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.*;
import tools.jackson.databind.json.JsonMapper;

/** 구조와 대응 관계를 검증하고 유효한 항목만 반환한다. 문자열 검사는 의미 정확성을 보장하지 않는다. */
@Component
public class TranslationResultValidator {
    private final ObjectMapper json=JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private static final Pattern NUMBERS=Pattern.compile("[0-9]+(?:[.,-][0-9]+)*%?");
    private static final Pattern UNITS=Pattern.compile("(?<![A-Za-z])(?:EA|KG|G|ML|mL|L)(?![A-Za-z])");
    public Result validate(List<Item> request,String body) {
        Set<String> all=new HashSet<>(); request.forEach(item -> all.add(item.key()));
        try {
            var root=json.readTree(body);
            if(root==null || !root.isObject() || !root.propertyNames().equals(Set.of("items")) || !root.path("items").isArray()) throw new IllegalArgumentException();
            Map<String,Item> expected=new HashMap<>(); request.forEach(item -> expected.put(item.key(),item));
            Map<String,String> valid=new HashMap<>(); Set<String> seen=new HashSet<>(),invalid=new HashSet<>();
            for(var output:root.path("items")) {
                if(!output.isObject() || !output.propertyNames().equals(Set.of("key","field","text")) || !output.path("key").isString()) throw new IllegalArgumentException();
                String key=output.path("key").asText();
                Item input=expected.get(key);
                if(input==null) throw new IllegalArgumentException();
                if(!seen.add(key)) { invalid.add(key); valid.remove(key); continue; }
                var text=output.path("text");
                if(!output.path("field").isString() || !input.field().equals(output.path("field").asText()) || !text.isString()
                        || text.asText().isBlank() || TranslationApproval.RESTRICTED.matcher(text.asText()).find()
                        || !numbers(input.text()).equals(numbers(text.asText()))
                        || !input.protectedValues().stream().allMatch(text.asText()::contains)
                        || !units(input.text()).equals(units(text.asText()))) invalid.add(key);
                else valid.put(key,text.asText());
            }
            invalid.addAll(all); invalid.removeAll(valid.keySet());
            invalid.forEach(valid::remove);
            return new Result(Map.copyOf(valid),Set.copyOf(invalid),null);
        } catch(Exception invalid) { return new Result(Map.of(),Set.copyOf(all),new Failure("INVALID_RESPONSE",true)); }
    }
    private static List<String> numbers(String text) { return NUMBERS.matcher(text).results().map(m->m.group()).sorted().toList(); }
    private static List<String> units(String text) { return UNITS.matcher(text).results().map(m->m.group()).sorted().toList(); }
}
