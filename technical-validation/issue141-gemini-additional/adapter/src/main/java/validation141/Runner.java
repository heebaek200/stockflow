package validation141;

import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import static validation141.Support.*;

/** 기본 실행은 사전 확인만 한다. 명시적 live 인수와 외부 확인 증빙 없이는 공급자를 만들지 않는다. */
public final class Runner {
    public static void main(String[] args) {
        try {
            Path root=Path.of("").toAbsolutePath().normalize();
            List<Dataset.Request> requests=Dataset.load(root);
            Approval approval=new Approval(root,System.getenv());
            approval.check(0,0);
            boolean single=args.length==1 && args[0].equals("live-one");
            if(args.length!=1 || !(args[0].equals("live") || single)) {
                System.out.println("사전 확인 완료: 실제 호출은 실행하지 않았습니다."); return;
            }
            Path state=root.resolve("state"); Files.createDirectories(state);
            try(var channel=FileChannel.open(state.resolve("run.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);
                var lock=channel.tryLock()) {
                require(lock!=null,"RUN_ALREADY_ACTIVE");
                Budget budget=new Budget(state.resolve("provider-attempts.ndjson"),approval,single ? 1 : 30);
                Path metrics=root.resolve("evidence/live-metrics.ndjson");
                // 모델·데이터·계획 변경 시 기존 응답을 다른 실험 결과로 재사용하지 않는다.
                String scope=cacheScope(root,approval.model());
                try(var adapter=GeminiAdapter.live(approval,budget)) {
                    boolean failed=false;
                    for(var request:selectRequests(requests,single)) {
                        if(!Files.exists(cachePath(root,scope,request))) waitForPermit(approval,budget);
                        int before=budget.used();
                        var result=runCase(root,scope,request,adapter,budget,metrics);
                        if(result.status().equals("FAILED")) {
                            failed=true;
                            System.out.println("실패: "+JSON.writeValueAsString(result.failure()));
                            // 전송 전의 공통 오류를 나머지 20개 케이스에서 반복하지 않는다.
                            require(budget.used()>before,"FAILED_BEFORE_TRANSPORT");
                            require(!single,"SINGLE_CASE_FAILED");
                        }
                    }
                    require(!failed,"VALIDATION_CASE_FAILED");
                }
                System.out.println("검증 종료: 실제 전송 시도 "+budget.used()+"회. 번역 품질은 별도 검토가 필요합니다.");
            }
        } catch(Blocked error) {
            System.out.println("차단: "+error.code); System.exit(2);
        } catch(Exception error) {
            System.out.println("차단: "+JSON.writeValueAsString(SafeFailure.describe(error))); System.exit(2);
        }
    }
    /** 단건 모드는 계획 파일을 변경하지 않고 기존 첫 시나리오만 선택한다. */
    static List<Dataset.Request> selectRequests(List<Dataset.Request> requests,boolean single) {
        require(!requests.isEmpty() && requests.getFirst().caseId().equals("case-1"),"CASE_ONE_MISSING");
        return single ? List.of(requests.getFirst()) : requests;
    }
    static String cacheScope(Path root,String model) {
        return sha(model+fileHash(root.resolve("synthetic-dataset.json"))+fileHash(root.resolve("call-plan.json"))+GeminiAdapter.contractHash());
    }
    /** 단건·전체 실행이 동일한 저장 및 재사용 경로를 사용한다. */
    static GeminiAdapter.Measurement runCase(Path root,String scope,Dataset.Request request,GeminiAdapter adapter,Budget budget,Path metrics) {
        int before=budget.used();
        var result=execute(root,scope,request,adapter);
        recordMetrics(metrics,request,result,budget.used()-before,budget.used());
        if(result.status().equals("COMPLETED")) {
            int used=budget.used();
            var reused=execute(root,scope,request,adapter);
            require(reused.status().equals("REUSED") && used==budget.used(),"REUSE_FAILED");
            recordMetrics(metrics,request,reused,0,used);
        }
        return result;
    }
    private static void waitForPermit(Approval approval,Budget budget) throws InterruptedException {
        while(true) {
            require(budget.used()<30,"CALL_LIMIT_30");
            try { approval.check(budget.used(),0); return; }
            catch(Blocked error) {
                if(!Set.of("WAIT_FOR_NEXT_MINUTE","WAIT_FOR_INTERVAL").contains(error.code)) throw error;
                Thread.sleep(1000);
            }
        }
    }
    private static Path cachePath(Path root,String scope,Dataset.Request request) {
        return root.resolve("state/cache/"+scope+"/"+request.caseId()+".json");
    }
    static GeminiAdapter.Measurement execute(Path root,String scope,Dataset.Request request,GeminiAdapter adapter) {
        Path cache=cachePath(root,scope,request);
        String requestHash=sha(JSON.writeValueAsString(request));
        if(Files.exists(cache)) {
            var stored=read(cache);
            require(text(stored,"requestHash").equals(requestHash),"CACHE_SCOPE_MISMATCH");
            var validated=Dataset.validate(request,JSON.writeValueAsString(stored.path("response")));
            return new GeminiAdapter.Measurement("REUSED",null,null,null,0,validated);
        }
        var result=adapter.translate(request);
        if(result.status().equals("COMPLETED")) {
            var response=Map.of("items",request.items().stream().map(item -> Map.of(
                    "key",item.key(),"field",item.field(),"text",result.translations().get(item.key()))).toList());
            // 응답은 합성 검증용 결과 캐시에만 저장한다. 측정 로그에는 원문·번역문을 남기지 않는다.
            write(cache,Map.of("requestHash",requestHash,"response",response));
        }
        return result;
    }
    static void recordMetrics(Path path,Dataset.Request request,GeminiAdapter.Measurement result,int attempts,int total) {
        Map<String,Object> row=new LinkedHashMap<>();
        row.put("at",Instant.now().toString()); row.put("caseId",request.caseId());
        row.put("language",request.language()); row.put("mode",request.mode()); row.put("items",request.items().size());
        row.put("status",result.status()); row.put("attempts",attempts); row.put("cumulativeAttempts",total);
        if(!result.failure().isEmpty()) row.put("failure",result.failure());
        row.put("inputTokens",result.inputTokens()); row.put("outputTokens",result.outputTokens()); row.put("totalTokens",result.totalTokens());
        row.put("elapsedMillis",result.elapsedMillis()); row.put("protectedValuesValidated",!result.translations().isEmpty());
        append(path,row);
    }
}
