package validation141;

import java.nio.file.Path;
import java.util.*;
import static validation141.Support.*;

/** 응답 본문을 출력하지 않고 필드 불일치 검사 위치와 진단 정보만 검증한다. */
public final class SchemaCheck {
    public static void main(String[] args) {
        var request=Dataset.load(Path.of("")).getFirst();
        var input=request.items().getFirst();
        Map<String,Object> item=new LinkedHashMap<>(Map.of("key",input.key(),"field",input.field(),"text",input.text()));
        String valid=JSON.writeValueAsString(Map.of("items",List.of(item)));
        require(Dataset.validate(request,valid).size()==1,"SCHEMA_VALID_REJECTED");
        mismatch(request,JSON.writeValueAsString(Map.of("items",List.of(item),"PRIVATE_EXTRA_KEY_CANARY",true)),
                "RESPONSE_ROOT_KEYS_MISMATCH",List.of(),1);
        mismatch(request,"{}","RESPONSE_ROOT_KEYS_MISMATCH",List.of("items"),0);
        item.put("PRIVATE_EXTRA_KEY_CANARY",true);
        mismatch(request,JSON.writeValueAsString(Map.of("items",List.of(item))),
                "RESPONSE_ITEM_KEYS_MISMATCH",List.of(),1);
        item.remove("PRIVATE_EXTRA_KEY_CANARY"); item.remove("text");
        mismatch(request,JSON.writeValueAsString(Map.of("items",List.of(item))),
                "RESPONSE_ITEM_KEYS_MISMATCH",List.of("text"),0);
        System.out.println("응답 스키마 관련 5개 검사 통과. 외부 호출 0회.");
    }
    private static void mismatch(Dataset.Request request,String response,String code,List<String> missing,int extras) {
        try { Dataset.validate(request,response); throw new IllegalStateException("잘못된 응답이 통과했습니다."); }
        catch(Blocked error) {
            require(error.code.equals(code),"SCHEMA_LOCATION_NOT_IDENTIFIED");
            String diagnostic=JSON.writeValueAsString(SafeFailure.describe(error));
            var cause=JSON.readTree(diagnostic).path("causes").get(0);
            require(cause.path("details").path("missingExpectedKeys").equals(JSON.valueToTree(missing))
                    && cause.path("details").path("unexpectedKeyCount").asInt(-1)==extras,"SCHEMA_DETAILS_MISSING");
            require(cause.path("sites").size()>0 && !diagnostic.contains("PRIVATE_EXTRA_KEY_CANARY")
                    && !diagnostic.contains(request.items().getFirst().text()),"SCHEMA_DIAGNOSTIC_UNSAFE");
        }
    }
}
