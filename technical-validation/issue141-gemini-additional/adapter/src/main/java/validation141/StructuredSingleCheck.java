package validation141;

import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.*;
import static validation141.Support.*;

/** 더미 키·루프백 모의 응답으로 구조화 요청과 단건 실행의 직접 영향만 검증한다. */
public final class StructuredSingleCheck {
    public static void main(String[] args) throws Exception {
        Path temp=Files.createTempDirectory("issue141-structured-single-");
        AtomicInteger hits=new AtomicInteger(); AtomicBoolean wireValid=new AtomicBoolean();
        AtomicInteger status=new AtomicInteger(200);
        AtomicBoolean extraField=new AtomicBoolean();
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var request=Dataset.load(Path.of("")).getFirst();
        String reply=JSON.writeValueAsString(Map.of("items",request.items().stream()
                .map(item->Map.of("key",item.key(),"field",item.field(),"text",item.text())).toList()));
        server.createContext("/v1/chat/completions",exchange->{
            hits.incrementAndGet();
            try {
                var body=JSON.readTree(new String(exchange.getRequestBody().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
                var format=body.path("response_format"); var schema=format.path("json_schema").path("schema");
                var item=schema.path("properties").path("items").path("items");
                Set<String> names=new HashSet<>(); item.path("required").forEach(value->names.add(value.asText()));
                wireValid.set(format.path("type").asText().equals("json_schema")
                        && format.path("json_schema").path("strict").asBoolean()
                        && schema.path("required").equals(JSON.readTree("[\"items\"]"))
                        && schema.path("additionalProperties").isBoolean() && !schema.path("additionalProperties").asBoolean()
                        && names.equals(Set.of("key","field","text"))
                        && item.path("additionalProperties").isBoolean() && !item.path("additionalProperties").asBoolean()
                        && java.util.stream.Stream.of("key","field","text").allMatch(name->item.path("properties").path(name).path("type").asText().equals("string"))
                        && body.path("messages").get(0).path("content").asText().contains("입력 전용"));
                String content=extraField.get() ? reply.replace("\"text\":","\"protectedValues\":[],\"text\":") : reply;
                byte[] bytes=JSON.writeValueAsString(Map.of("id","local","object","chat.completion","created",1,"model","local-test-model",
                        "choices",List.of(Map.of("index",0,"message",Map.of("role","assistant","content",content),"finish_reason","stop")),
                        "usage",Map.of("prompt_tokens",11,"completion_tokens",7,"total_tokens",18))).getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type","application/json"); exchange.getResponseHeaders().set("Retry-After","0");
                exchange.sendResponseHeaders(status.get(),bytes.length);
                exchange.getResponseBody().write(bytes);
            } finally { exchange.close(); }
        }); server.start();
        try {
            var all=Dataset.load(Path.of(""));
            require(Runner.selectRequests(all,true).size()==1 && Runner.selectRequests(all,true).getFirst().caseId().equals("case-1")
                    && Runner.selectRequests(all,false).size()==21,"SINGLE_SELECTION_FAILED");
            String scope=Runner.cacheScope(Path.of(""),"local-test-model");
            Path ledger=temp.resolve("state/provider-attempts.ndjson"), metrics=temp.resolve("metrics");
            Budget budget=new Budget(ledger,(used,bytes)->{},1);
            try(var adapter=GeminiAdapter.local("http://127.0.0.1:"+server.getAddress().getPort()+"/v1/",budget,Duration.ofSeconds(2))) {
                var result=Runner.runCase(temp,scope,request,adapter,budget,metrics);
                require(result.status().equals("COMPLETED") && hits.get()==1,"STRUCTURED_LOCAL_FAILED");
                require(wireValid.get(),"STRUCTURED_WIRE_OPTIONS_MISSING");
                var rows=Files.readAllLines(metrics);
                require(rows.size()==2 && JSON.readTree(rows.get(0)).path("attempts").asInt()==1
                        && JSON.readTree(rows.get(1)).path("status").asText().equals("REUSED")
                        && JSON.readTree(rows.get(1)).path("attempts").asInt()==0 && budget.used()==1,"AUTOMATIC_REUSE_FAILED");
                var denied=adapter.translate(request);
                require(denied.status().equals("FAILED") && JSON.writeValueAsString(denied.failure()).contains("RUN_CALL_LIMIT")
                        && hits.get()==1 && budget.used()==1,"SINGLE_LIMIT_FAILED");
            }
            Budget resumed=new Budget(ledger,(used,bytes)->{});
            try(var adapter=GeminiAdapter.local("http://127.0.0.1:"+server.getAddress().getPort()+"/v1/",resumed,Duration.ofSeconds(2))) {
                var cached=Runner.runCase(temp,Runner.cacheScope(Path.of(""),"local-test-model"),
                        Runner.selectRequests(all,false).getFirst(),adapter,resumed,metrics);
                require(cached.status().equals("REUSED") && hits.get()==1 && resumed.used()==1,"FULL_RUN_CACHE_REUSE_FAILED");
            }
            status.set(503);
            Budget failed=new Budget(temp.resolve("failed-ledger"),(used,bytes)->{},1);
            try(var adapter=GeminiAdapter.local("http://127.0.0.1:"+server.getAddress().getPort()+"/v1/",failed,Duration.ofSeconds(2))) {
                var result=Runner.runCase(temp,"failure",request,adapter,failed,temp.resolve("failure-metrics"));
                require(result.status().equals("FAILED") && hits.get()==2 && failed.used()==1
                        && !Files.exists(temp.resolve("state/cache/failure/case-1.json")),"SINGLE_RETRIED_OR_CACHED_FAILURE");
            }
            status.set(200); extraField.set(true);
            Budget malformed=new Budget(temp.resolve("malformed-ledger"),(used,bytes)->{},1);
            try(var adapter=GeminiAdapter.local("http://127.0.0.1:"+server.getAddress().getPort()+"/v1/",malformed,Duration.ofSeconds(2))) {
                var result=Runner.runCase(temp,"malformed",request,adapter,malformed,temp.resolve("malformed-metrics"));
                require(result.status().equals("FAILED") && hits.get()==3 && malformed.used()==1
                        && JSON.writeValueAsString(result.failure()).contains("RESPONSE_ITEM_KEYS_MISMATCH")
                        && !Files.exists(temp.resolve("state/cache/malformed/case-1.json")),"VALIDATOR_RELAXED");
            }
            Path cap=temp.resolve("cap-ledger");
            StringBuilder historical=new StringBuilder();
            for(int i=1;i<=29;i++) historical.append(JSON.writeValueAsString(Map.of("attempt",i,"at","2026-01-01T00:00:00Z"))).append('\n');
            Files.writeString(cap,historical);
            require(new Budget(cap,(used,bytes)->{},1).reserve(1)==30,"GLOBAL_LIMIT_CHANGED");
            try { new Budget(cap,(used,bytes)->{},1).reserve(1); throw new IllegalStateException("누적 한도 누락"); }
            catch(Blocked error) { require(error.code.equals("CALL_LIMIT_30"),"GLOBAL_LIMIT_RESET"); }
            System.out.println("관련 8개 검사 통과: 스키마·단건 선택·재사용·단건 상한·전체 실행 재사용·재시도 차단·검증 유지·누적 상한. 외부 호출 0회.");
        } finally {
            server.stop(0);
            try(var paths=Files.walk(temp)) { for(Path p:paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p); }
        }
    }
}
