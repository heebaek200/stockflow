package validation141;

import java.nio.file.*;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.Map;
import java.util.LinkedHashMap;
import java.time.Instant;
import static validation141.Support.*;

/** 실제 주소 형식을 사용하되 예산 검사에서 반드시 중단하는 무전송 회귀 검사다. */
public final class FocusedCheck {
    public static void main(String[] args) throws Exception {
        Path temp=Files.createTempDirectory("issue141-focused-");
        AtomicInteger reached=new AtomicInteger();
        try {
            approvalUnderLock(temp);
            var constructor=GeminiAdapter.class.getDeclaredConstructor(String.class,String.class,String.class,Budget.class,Duration.class,boolean.class);
            constructor.setAccessible(true);
            Budget budget=new Budget(temp.resolve("ledger"),(used,bytes)->{
                reached.incrementAndGet(); throw new Blocked("FOCUSED_STOP_BEFORE_NETWORK");
            });
            try(var adapter=constructor.newInstance(GeminiAdapter.GEMINI_URL,"dummy-local-key","gemini-3.5-flash-lite",budget,Duration.ofSeconds(1),false)) {
                var result=adapter.translate(Dataset.load(Path.of("")).getFirst());
                System.out.println("전송 전 예산 검사 도달="+reached.get()+", 결과="+result.status());
                require(reached.get()==1 && budget.used()==0,"FOCUSED_CHECK_FAILED");
                require(JSON.writeValueAsString(result.failure()).contains("FOCUSED_STOP_BEFORE_NETWORK"),"CAUSE_NOT_RECORDED");
            }
            var sample=Dataset.load(Path.of("")).getFirst();
            var approval=new Approval(Path.of(""),Map.of("GEMINI_API_KEY","dummy-key","GEMINI_MODEL","gemini-3.5-flash-lite"));
            try(var adapter=GeminiAdapter.diagnostic(approval,budget)) {
                var result=adapter.translate(sample);
                require(JSON.writeValueAsString(result.failure()).contains("DIAGNOSTIC_SEND_BLOCKED")
                        && budget.used()==0 && reached.get()==1,"DIAGNOSTIC_SENT_REQUEST");
                Path metrics=temp.resolve("metrics");
                Runner.recordMetrics(metrics,sample,result,0,0);
                String saved=Files.readString(metrics);
                require(saved.contains("DIAGNOSTIC_SEND_BLOCKED") && !saved.contains("dummy-key")
                        && !saved.contains(sample.items().getFirst().text()),"UNSAFE_METRICS");
            }
            String canary="PRIVATE_KEY_BODY_CANARY";
            String failure=JSON.writeValueAsString(SafeFailure.describe(new IllegalArgumentException(canary,
                    new java.io.IOException(canary))));
            require(!failure.contains(canary) && failure.contains("IllegalArgumentException")
                    && failure.contains("IOException"),"UNSAFE_FAILURE");
            var invalid=new Approval(Path.of(""),Map.of("GEMINI_API_KEY","dummy\nkey","GEMINI_MODEL","gemini-3.5-flash-lite"));
            try(var adapter=GeminiAdapter.diagnostic(invalid,budget)) {
                var result=adapter.translate(sample);
                require(!JSON.writeValueAsString(result.failure()).contains("DIAGNOSTIC_SEND_BLOCKED")
                        && !result.failure().isEmpty() && budget.used()==0,"PRE_TRANSPORT_FAILURE_LOST");
            }
            System.out.println("관련 검증 6개 통과: Windows 잠금·전송 경로·진단 차단·안전한 측정 기록·예외 비식별화·전송 전 실패 기록. 외부 호출 0회.");
        } finally {
            try(var paths=Files.walk(temp)) {
                for(Path p:paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
    }
    /** Windows에서도 실제 승인 검사와 원장 예약을 함께 수행할 수 있어야 한다. */
    private static void approvalUnderLock(Path temp) throws Exception {
        Path root=temp.resolve("approval-lock"); Files.createDirectories(root);
        for(String name:java.util.List.of("synthetic-dataset.json","candidate-manifest.json","call-plan.json"))
            Files.copy(Path.of(name),root.resolve(name));
        Map<String,Object> data=new LinkedHashMap<>();
        for(String name:java.util.List.of("keyUsageAuthorized","freeTierConfirmed","paidBillingDisabled","recommendationUsageConfirmed","syntheticDataApproved")) data.put(name,true);
        data.put("approvedBy","로컬 검사"); data.put("evidenceReference","외부 호출 없는 임시 승인"); data.put("projectId","dummy");
        data.put("verifiedAt",Instant.now().minusSeconds(1).toString()); data.put("validUntil",Instant.now().plusSeconds(120).toString());
        data.put("model","gemini-3.5-flash-lite"); data.put("keySha256",sha("dummy-key"));
        data.put("datasetSha256",fileHash(root.resolve("synthetic-dataset.json")));
        data.put("manifestSha256",fileHash(root.resolve("candidate-manifest.json")));
        data.put("planSha256",fileHash(root.resolve("call-plan.json")));
        data.put("remainingDayRequests",500); data.put("remainingMinuteRequests",15); data.put("remainingMinuteInputTokens",250000);
        data.put("recommendationReservedDayRequests",50); data.put("recommendationReservedMinuteRequests",2);
        data.put("recommendationReservedMinuteInputTokens",50000); data.put("minimumIntervalMillis",61000);
        Path file=root.resolve("approval.local.json"); write(file,data);
        Approval approval=new Approval(root,Map.of("GEMINI_API_KEY","dummy-key","GEMINI_MODEL","gemini-3.5-flash-lite",
                "GEMINI_VALIDATION_LIVE_CONFIRM","ISSUE141_FREE_TIER_APPROVED","GEMINI_VALIDATION_APPROVAL_FILE",file.toString()));
        approval.check(0,0);
        Budget budget=new Budget(root.resolve("state/provider-attempts.ndjson"),approval);
        try { require(budget.reserve(100)==1,"LOCKED_APPROVAL_FAILED"); }
        catch(Blocked error) { System.out.println("원장 잠금 중 승인 검사 실패 코드="+error.code); throw error; }
        try { budget.reserve(100); throw new IllegalStateException("분당 제한 누락"); }
        catch(Blocked error) { require(error.code.equals("WAIT_FOR_NEXT_MINUTE"),"RATE_GUARD_CHANGED"); }
        require(budget.used()==1,"FAILED_RESERVATION_COUNTED");
        System.out.println("Windows 원장 잠금 중 승인 검사·예약 1회 및 분당 제한 통과: 외부 전송 없음.");
    }
}
