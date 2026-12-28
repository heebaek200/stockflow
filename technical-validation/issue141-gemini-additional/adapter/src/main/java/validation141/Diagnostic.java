package validation141;

import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import static validation141.Support.*;

/** 기존 환경변수로 요청을 구성하되 공급자 원장·네트워크에는 접근하지 않는다. */
public final class Diagnostic {
    public static void main(String[] args) {
        Map<String,Object> evidence=new LinkedHashMap<>();
        evidence.put("at",Instant.now().toString());
        evidence.put("mode","DIAGNOSTIC_NO_NETWORK");
        evidence.put("externalAttempts",0);
        Path root=Path.of("").toAbsolutePath().normalize();
        int exit=2;
        try {
            Budget forbidden=new Budget(root.resolve("state/provider-attempts.ndjson"),(used,bytes)->{
                throw new Blocked("DIAGNOSTIC_GUARD_BREACH");
            });
            try(var adapter=GeminiAdapter.diagnostic(new Approval(root,System.getenv()),forbidden)) {
                var result=adapter.translate(Dataset.load(root).getFirst());
                evidence.put("failure",result.failure());
                boolean blocked=JSON.writeValueAsString(result.failure()).contains("DIAGNOSTIC_SEND_BLOCKED");
                evidence.put("requestReady",blocked);
                exit=blocked ? 0 : 2;
            }
        } catch(Exception error) {
            evidence.put("requestReady",false);
            evidence.put("failure",SafeFailure.describe(error));
        }
        try {
            write(root.resolve("evidence/diagnostic-"+UUID.randomUUID()+".json"),evidence);
            System.out.println(JSON.writeValueAsString(evidence));
        } catch(Exception ignored) {
            System.out.println("DIAGNOSTIC_EVIDENCE_WRITE_FAILED"); exit=2;
        }
        System.exit(exit);
    }
}
