package validation141;

import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import static validation141.Support.*;

/** 관리자 확인 증빙을 읽는 차단기다. 공급자 계정 상태를 자동 조회하는 기능은 아니다. */
final class Approval implements Budget.Guard {
    private final Path root;
    private final Map<String,String> environment;
    Approval(Path root, Map<String,String> environment) { this.root=root; this.environment=environment; }
    String key() { return required("GEMINI_API_KEY"); }
    String model() {
        String model=required("GEMINI_MODEL");
        require(model.matches("[a-zA-Z0-9._/-]{1,100}"),"INVALID_MODEL");
        return model;
    }
    private String required(String name) {
        String value=environment.get(name);
        require(value!=null && !value.isBlank(), "ENVIRONMENT_NOT_READY");
        return value;
    }
    private tools.jackson.databind.JsonNode document() {
        require("ISSUE141_FREE_TIER_APPROVED".equals(environment.get("GEMINI_VALIDATION_LIVE_CONFIRM")), "LIVE_NOT_APPROVED");
        Path path=Path.of(required("GEMINI_VALIDATION_APPROVAL_FILE")).toAbsolutePath().normalize();
        require(!path.equals(root.resolve("approval.example.json").toAbsolutePath().normalize()), "EXAMPLE_NOT_APPROVAL");
        return read(path);
    }
    @Override public void check(int alreadyUsed, long inputBytes) {
        check(alreadyUsed,inputBytes,null);
    }
    @Override public void check(int alreadyUsed,long inputBytes,List<String> lockedLedger) {
        try {
            var approval=document();
            for (String field:List.of("keyUsageAuthorized","freeTierConfirmed","paidBillingDisabled","recommendationUsageConfirmed","syntheticDataApproved"))
                require(approval.path(field).isBoolean() && approval.path(field).asBoolean(), "APPROVAL_INCOMPLETE");
            for(String field:List.of("approvedBy","evidenceReference","projectId")) text(approval,field);
            Instant verified=Instant.parse(text(approval,"verifiedAt")), expires=Instant.parse(text(approval,"validUntil")), now=Instant.now();
            require(!verified.isAfter(now) && expires.isAfter(now) && expires.isAfter(verified), "APPROVAL_EXPIRED");
            require(text(approval,"model").equals(model()) && text(approval,"keySha256").equals(sha(key())), "CREDENTIAL_APPROVAL_MISMATCH");
            for (var pair:Map.of("datasetSha256","synthetic-dataset.json","manifestSha256","candidate-manifest.json","planSha256","call-plan.json").entrySet())
                require(text(approval,pair.getKey()).equals(fileHash(root.resolve(pair.getValue()))), "APPROVED_DATA_CHANGED");
            long reservedDay=number(approval,"recommendationReservedDayRequests"), reservedMinute=number(approval,"recommendationReservedMinuteRequests");
            long reservedTokens=number(approval,"recommendationReservedMinuteInputTokens");
            require(reservedDay>0 && reservedMinute>0 && reservedTokens>0, "RECOMMENDATION_RESERVE_MISSING");
            require(number(approval,"remainingDayRequests") > reservedDay+alreadyUsed
                    && number(approval,"remainingMinuteRequests") > reservedMinute, "QUOTA_UNAVAILABLE");
            // 바이트 기반 보수적 사전 점검일 뿐 실제 토큰 사용량의 측정값이 아니다.
            require(number(approval,"remainingMinuteInputTokens") > reservedTokens+inputBytes+4096, "TOKEN_HEADROOM_UNAVAILABLE");
            long interval=number(approval,"minimumIntervalMillis");
            require(interval>0, "RATE_INTERVAL_MISSING");
            // 최근 1분의 예약을 서버 합산 증빙의 잔여량에서 추가 차감한다.
            Path ledger=root.resolve("state/provider-attempts.ndjson");
            long recent=0;
            Instant last=null;
            List<String> entries=lockedLedger!=null ? lockedLedger :
                    (Files.exists(ledger) ? Files.readAllLines(ledger) : List.of());
            for(String line:entries) {
                Instant at=Instant.parse(text(JSON.readTree(line),"at"));
                if(at.isAfter(now.minusSeconds(60))) recent++;
                if(last==null || at.isAfter(last)) last=at;
            }
            require(number(approval,"remainingMinuteRequests") > reservedMinute+recent, "MINUTE_QUOTA_UNAVAILABLE");
            // 직전 호출의 입력·출력 비용을 모르므로 새 분 창에서만 다음 호출을 허용한다.
            require(recent==0, "WAIT_FOR_NEXT_MINUTE");
            require(last==null || now.toEpochMilli()-last.toEpochMilli()>=interval, "WAIT_FOR_INTERVAL");
        } catch(Blocked error) { throw error; }
        catch(Exception error) { throw new Blocked("INVALID_APPROVAL",error); }
    }
}
