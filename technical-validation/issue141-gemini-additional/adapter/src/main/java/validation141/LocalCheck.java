package validation141;

import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static validation141.Support.*;

/** 외부 통신 없이 실제 Spring AI 전송 경로를 루프백 모의 공급자에 연결한다. */
public final class LocalCheck {
    private static final List<Map<String,Object>> checks=new ArrayList<>();
    private static final String CANARY="PRIVATE_CANARY_DO_NOT_LOG";
    private static Path temp;
    private static void check(String name,boolean pass) { checks.add(Map.of("name",name,"passed",pass)); require(pass,"LOCAL_CHECK_FAILED"); }
    private static boolean denied(Runnable action) { try { action.run(); return false; } catch(Blocked expected) { return true; } }
    public static void main(String[] args) throws Exception {
        if(args.length==2 && args[0].equals("reserve")) {
            try { new Budget(Path.of(args[1]),(used,bytes)->{}).reserve(1); System.exit(0); }
            catch(Blocked expected) { System.exit(2); }
        }
        Path root=Path.of("").toAbsolutePath();
        temp=Files.createTempDirectory("issue141-local-");
        ByteArrayOutputStream output=new ByteArrayOutputStream();
        PrintStream originalOut=System.out, originalErr=System.err;
        boolean passed=false;
        try(PrintStream capture=new PrintStream(output,true,java.nio.charset.StandardCharsets.UTF_8)) {
            System.setOut(capture); System.setErr(capture);
            run(root);
            check("SDK 오류·측정 로그에 원문·번역문·키·공급자 오류 비노출",!output.toString(java.nio.charset.StandardCharsets.UTF_8).contains(CANARY));
            passed=true;
        } catch(Exception ignored) {
            checks.add(Map.of("name","로컬 검증 완료","passed",false));
        } finally {
            System.setOut(originalOut); System.setErr(originalErr);
            // 이번 실행이 생성한 OS 임시 경로만 정리한다. 기존 검증 자료를 삭제하지 않는다.
            try(var paths=Files.walk(temp)) { for(Path p:paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p); }
        }
        Map<String,Object> evidence=new LinkedHashMap<>();
        evidence.put("checkedAt",Instant.now().toString()); evidence.put("passed",checks.stream().filter(x->Boolean.TRUE.equals(x.get("passed"))).count());
        evidence.put("failed",checks.stream().filter(x->!Boolean.TRUE.equals(x.get("passed"))).count());
        evidence.put("checks",checks); evidence.put("realGeminiCalls",0); evidence.put("paidApiCalls",0);
        evidence.put("translationQualityMeasured",false); evidence.put("networkScope","127.0.0.1 전용 모의 HTTP");
        evidence.put("springAiVersion","2.0.3"); evidence.put("javaVersion",System.getProperty("java.version"));
        Path result=root.resolve("evidence/adapter-local-"+System.currentTimeMillis()+".json"); write(result,evidence);
        System.out.println(JSON.writeValueAsString(Map.of("passed",evidence.get("passed"),"failed",evidence.get("failed"),"realGeminiCalls",0)));
        if(!passed) System.exit(1);
    }
    private static void run(Path root) throws Exception {
        var requests=Dataset.load(root);
        check("기존 21회 계획·언어별 7회·20건 배치 유지",requests.size()==21 && requests.stream().filter(x->x.items().size()==20).count()==3);
        var sample=requests.get(0);
        String valid=response(sample,false);
        check("항목 순서와 무관한 키·필드 대응",Dataset.validate(sample,valid).size()==1);
        var batch=requests.get(14);
        check("배치 순서를 바꿔도 전체 항목 대응",Dataset.validate(batch,response(batch,true)).size()==batch.items().size());
        check("누락 응답 차단",denied(()->Dataset.validate(batch,"{\"items\":[]}")));
        check("중복 JSON 키 차단",denied(()->Dataset.validate(sample,"{\"items\":[],\"items\":[]}")));
        check("미등록 응답 필드 차단",denied(()->Dataset.validate(sample,valid.replaceFirst("\\{","{\"extra\":1,"))));
        check("항목 키·필드 불일치 차단",denied(()->Dataset.validate(sample,valid.replace("i0","unknown")))
                && denied(()->Dataset.validate(sample,valid.replace("title","name"))));
        var body=requests.get(1);
        String bodyResponse=response(body,false);
        check("숫자·날짜·단위·상품명 훼손 차단",List.of(new String[]{"12 EA","13 EA"},new String[]{"150 G","150 ML"},new String[]{"2026-12-22","2026-12-23"},new String[]{"DEMO-BEAN A","OTHER-BEAN"})
                .stream().allMatch(pair->denied(()->Dataset.validate(body,bodyResponse.replace(pair[0],pair[1])))));
        check("잘못된 JSON·빈 번역 차단",denied(()->Dataset.validate(sample,"invalid"))
                && denied(()->Dataset.validate(sample,valid.replace(sample.items().get(0).text(),""))));
        var missing=new Approval(root,Map.of());
        check("키·Free Tier 확인 전 전송 차단",denied(()->GeminiAdapter.live(missing,new Budget(temp.resolve("blocked"),missing))));
        approvalChecks(root);
        transportChecks(root,sample);
        budgetChecks();
    }
    private static void approvalChecks(Path root) throws Exception {
        Path file=temp.resolve("approval.json"); String key="local-only-test-key";
        Map<String,Object> data=new LinkedHashMap<>();
        for(String field:List.of("keyUsageAuthorized","freeTierConfirmed","paidBillingDisabled","recommendationUsageConfirmed","syntheticDataApproved")) data.put(field,true);
        data.put("approvedBy","local-check");data.put("evidenceReference","로컬 분기 검사 전용, 실제 실행 승인 아님");data.put("projectId","local");
        data.put("verifiedAt",Instant.now().minusSeconds(1).toString());data.put("validUntil",Instant.now().plusSeconds(300).toString());
        data.put("model","local-test-model");data.put("keySha256",sha(key));
        data.put("datasetSha256",fileHash(root.resolve("synthetic-dataset.json")));data.put("manifestSha256",fileHash(root.resolve("candidate-manifest.json")));data.put("planSha256",fileHash(root.resolve("call-plan.json")));
        data.put("remainingDayRequests",40);data.put("remainingMinuteRequests",10);data.put("remainingMinuteInputTokens",100000);
        data.put("recommendationReservedDayRequests",5);data.put("recommendationReservedMinuteRequests",2);data.put("recommendationReservedMinuteInputTokens",1000);data.put("minimumIntervalMillis",1);
        Map<String,String> env=Map.of("GEMINI_VALIDATION_LIVE_CONFIRM","ISSUE141_FREE_TIER_APPROVED","GEMINI_VALIDATION_APPROVAL_FILE",file.toString(),"GEMINI_API_KEY",key,"GEMINI_MODEL","local-test-model");
        Approval approval=new Approval(root,env);
        Files.writeString(file,JSON.writeValueAsString(data)); approval.check(0,100);
        check("확인 증빙·모델·키·데이터 지문 일치 분기",true);
        for(String field:List.of("freeTierConfirmed","keyUsageAuthorized","recommendationUsageConfirmed","syntheticDataApproved","paidBillingDisabled")) {
            data.put(field,false);Files.writeString(file,JSON.writeValueAsString(data));
            check(field+" 미확인 차단",denied(()->approval.check(0,0)));data.put(field,true);
        }
        Object before=data.put("validUntil",Instant.now().minusSeconds(1).toString());Files.writeString(file,JSON.writeValueAsString(data));
        check("만료 확인 자료 차단",denied(()->approval.check(0,0)));data.put("validUntil",before);
        before=data.put("remainingDayRequests",5);Files.writeString(file,JSON.writeValueAsString(data));
        check("추천 예약량을 제외한 잔여량 부족 차단",denied(()->approval.check(0,0)));data.put("remainingDayRequests",before);
        before=data.put("datasetSha256","changed");Files.writeString(file,JSON.writeValueAsString(data));
        check("승인 원문·계획 변경 시 차단",denied(()->approval.check(0,0)));data.put("datasetSha256",before);
        data.put("keySha256","wrong-key");Files.writeString(file,JSON.writeValueAsString(data));
        check("승인된 키와 환경변수 불일치 차단",denied(()->approval.check(0,0)));
    }
    private static void transportChecks(Path root,Dataset.Request sample) throws Exception {
        AtomicInteger hits=new AtomicInteger(), status=new AtomicInteger(200), delay=new AtomicInteger();
        var includeUsage=new java.util.concurrent.atomic.AtomicBoolean(true);
        var finishReason=new java.util.concurrent.atomic.AtomicReference<>("stop");
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        ExecutorService executor=Executors.newCachedThreadPool(r->{Thread t=new Thread(r);t.setDaemon(true);return t;});server.setExecutor(executor);
        server.createContext("/v1/chat/completions",exchange->{
            hits.incrementAndGet();exchange.getRequestBody().readAllBytes();
            try {
                if(delay.get()>0) Thread.sleep(delay.get());
                Map<String,Object> completion=new LinkedHashMap<>(Map.of("id","local","object","chat.completion","created",1,"model","local-test-model",
                        "choices",List.of(Map.of("index",0,"message",Map.of("role","assistant","content",response(sample,false)),"finish_reason",finishReason.get()))));
                if(includeUsage.get()) completion.put("usage",Map.of("prompt_tokens",11,"completion_tokens",7,"total_tokens",18));
                String body=status.get()==200 ? JSON.writeValueAsString(completion) : CANARY;
                exchange.getResponseHeaders().set("Content-Type","application/json");exchange.getResponseHeaders().set("Retry-After","0");exchange.getResponseHeaders().set("Location","https://example.invalid/");
                byte[] bytes=body.getBytes(java.nio.charset.StandardCharsets.UTF_8);exchange.sendResponseHeaders(status.get(),bytes.length);exchange.getResponseBody().write(bytes);
            } catch(Exception ignored) {} finally {exchange.close();}
        });server.start();
        String url="http://127.0.0.1:"+server.getAddress().getPort()+"/v1/";
        Budget budget=new Budget(temp.resolve("transport-ledger"),(used,bytes)->{});
        try(var adapter=GeminiAdapter.local(url,budget,Duration.ofSeconds(3))) {
            var result=Runner.execute(temp,"local",sample,adapter);
            check("실제 Spring AI 경로의 입출력 토큰·시간·호출 수 수집",result.status().equals("COMPLETED") && result.inputTokens()==11 && result.outputTokens()==7 && result.totalTokens()==18 && result.elapsedMillis()>=0 && hits.get()==1 && budget.used()==1);
            check("동일 검증 케이스의 완료 캐시 재사용 추가 호출 0회",Runner.execute(temp,"local",sample,adapter).status().equals("REUSED") && hits.get()==1 && budget.used()==1);
            Path metrics=temp.resolve("metrics.ndjson");Runner.recordMetrics(metrics,sample,result,1,1);
            String log=Files.readString(metrics);
            check("측정 로그에 원문·번역문·API 키 비노출",!log.contains(sample.items().get(0).text()) && !log.contains("local-test-key") && !log.contains("translations"));
            includeUsage.set(false);
            var unmeasured=adapter.translate(sample);
            check("토큰 메타데이터 누락은 0이 아닌 미측정으로 보존",unmeasured.status().equals("COMPLETED") && unmeasured.inputTokens()==null && unmeasured.outputTokens()==null && unmeasured.totalTokens()==null);
            includeUsage.set(true);finishReason.set("length");
            var truncated=adapter.translate(sample);
            check("잘린 생성 결과는 저장 차단하되 사용 토큰은 보존",truncated.status().equals("FAILED") && truncated.inputTokens()==11 && truncated.outputTokens()==7);
            finishReason.set("stop");
            for(int httpStatus:List.of(429,500,503,408,302)) {
                status.set(httpStatus);int previous=hits.get(),used=budget.used();
                var failure=adapter.translate(sample);
                check(httpStatus+" 실패도 1회 계수·자동 재시도/리다이렉트 없음",failure.status().equals("FAILED") && hits.get()==previous+1 && budget.used()==used+1 && failure.inputTokens()==null);
            }
            status.set(200);delay.set(500);
            try(var fast=GeminiAdapter.local(url,budget,Duration.ofMillis(100))) {
                int previous=hits.get(),used=budget.used();var failure=fast.translate(sample);
                check("응답 타임아웃 1회 계수·재시도 없음",failure.status().equals("FAILED") && hits.get()==previous+1 && budget.used()==used+1);
            }
        } finally {server.stop(0);executor.shutdownNow();}
        int before=budget.used();
        try(var closed=GeminiAdapter.local(url,budget,Duration.ofMillis(150))) {
            check("연결 실패도 시도 예산 소비",closed.translate(sample).status().equals("FAILED") && budget.used()==before+1);
        }
        check("로컬 팩토리의 외부 주소 주입 차단",denied(()->GeminiAdapter.local("https://example.invalid/",budget,Duration.ofSeconds(1))));
    }
    private static void budgetChecks() throws Exception {
        Path ledger=temp.resolve("limit-ledger");Budget budget=new Budget(ledger,(used,bytes)->{});
        for(int i=0;i<29;i++) budget.reserve(1);
        String java=Path.of(System.getProperty("java.home"),"bin","java.exe").toString();
        String cp=System.getProperty("java.class.path");
        Process a=new ProcessBuilder(java,"-cp",cp,LocalCheck.class.getName(),"reserve",ledger.toString()).start();
        Process b=new ProcessBuilder(java,"-cp",cp,LocalCheck.class.getName(),"reserve",ledger.toString()).start();
        require(a.waitFor(10,TimeUnit.SECONDS) && b.waitFor(10,TimeUnit.SECONDS),"CHILD_TIMEOUT");
        check("두 JVM 동시 선점에서 30회만 허용·재시작 후 31회 차단",((a.exitValue()==0 && b.exitValue()==2)||(a.exitValue()==2 && b.exitValue()==0))
                && budget.used()==30 && denied(()->new Budget(ledger,(used,bytes)->{}).reserve(1)));
        Files.writeString(temp.resolve("broken-ledger"),"broken");
        check("손상된 영속 카운터는 초기화하지 않고 차단",denied(()->new Budget(temp.resolve("broken-ledger"),(used,bytes)->{}).reserve(1)));
    }
    private static String response(Dataset.Request request,boolean reverse) {
        List<Map<String,String>> items=new ArrayList<>(request.items().stream().map(item->Map.of("key",item.key(),"field",item.field(),"text",item.text())).toList());
        if(reverse) Collections.reverse(items);
        return JSON.writeValueAsString(Map.of("items",items));
    }
}
