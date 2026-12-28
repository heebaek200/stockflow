package validation141;

import java.util.*;

/** 공급자 HTTP 코드만 허용하고 일반 예외 메시지·헤더·본문은 기록하지 않는다. */
final class SafeFailure {
    static Map<String,Object> describe(Throwable error) {
        List<Map<String,Object>> causes=new ArrayList<>();
        Set<Throwable> seen=Collections.newSetFromMap(new IdentityHashMap<>());
        for(Throwable current=error; current!=null && causes.size()<8 && seen.add(current); current=current.getCause()) {
            Map<String,Object> cause=new LinkedHashMap<>();
            cause.put("type",current.getClass().getName());
            if(current instanceof java.io.IOException && current.getMessage()!=null
                    && current.getMessage().matches("PROVIDER_HTTP_[1-5][0-9]{2}")) {
                cause.put("code",current.getMessage());
            }
            if(current instanceof Support.Blocked blocked) {
                cause.put("code",blocked.code);
                if(!blocked.details.isEmpty()) cause.put("details",blocked.details);
            }
            cause.put("sites",Arrays.stream(current.getStackTrace()).limit(5)
                    .map(frame->frame.getClassName()+"."+frame.getMethodName()+":"+frame.getLineNumber()).toList());
            causes.add(cause);
        }
        return Map.of("code","EXECUTION_FAILED","causes",causes);
    }
}
