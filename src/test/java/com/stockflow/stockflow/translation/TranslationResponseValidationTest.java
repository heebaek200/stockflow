package com.stockflow.stockflow.translation;

import static org.assertj.core.api.Assertions.*;
import com.stockflow.stockflow.translation.service.TranslationResultValidator;
import com.stockflow.stockflow.translation.provider.TranslationProvider.Item;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** 공급자 호출 없이 구조와 보호값의 실패 경계를 검사한다. */
class TranslationResponseValidationTest {
    private final TranslationResultValidator validator=new TranslationResultValidator();
    private final List<Item> request=List.of(new Item("i0","content","DEMO-BEAN A 12 EA 2026-12-22",List.of("DEMO-BEAN A")),
            new Item("i1","title","합성 제목",List.of()));
    @ParameterizedTest
    @ValueSource(strings={"13 EA 2026-12-22","12 G 2026-12-22","12 EA 2026-12-23"})
    void changedProtectedNumbersDatesAndUnitsRejectOnlyAffectedItem(String text) {
        var result=validator.validate(request,"{\"items\":[{\"key\":\"i0\",\"field\":\"content\",\"text\":\"DEMO-BEAN A "+text+"\"},{\"key\":\"i1\",\"field\":\"title\",\"text\":\"Synthetic title\"}]}");
        assertThat(result.translations()).containsOnlyKeys("i1");
        assertThat(result.invalidKeys()).containsExactly("i0");
    }
    @Test void duplicateMissingAndBlankItemsAreNotSaved() {
        var result=validator.validate(request,"{\"items\":[{\"key\":\"i1\",\"field\":\"title\",\"text\":\"Title\"},{\"key\":\"i1\",\"field\":\"title\",\"text\":\"Title\"}]}");
        assertThat(result.translations()).isEmpty(); assertThat(result.invalidKeys()).containsExactlyInAnyOrder("i0","i1");
        assertThat(validator.validate(request,"{\"items\":[{\"key\":\"i1\",\"field\":\"title\",\"text\":\" \"}]}").translations()).isEmpty();
    }
    @ParameterizedTest
    @ValueSource(strings={"not-json","{\"items\":[],\"other\":true}","{\"items\":[],\"items\":[]}",
            "{\"items\":[{\"key\":\"unknown\",\"field\":\"title\",\"text\":\"x\"}]}","{\"items\":[]} {}"})
    void malformedUnknownAndDuplicateJsonKeysRejectResponse(String body) {
        var result=validator.validate(request,body); assertThat(result.translations()).isEmpty(); assertThat(result.failure().code()).isEqualTo("INVALID_RESPONSE");
    }
    @Test void mismatchedFieldAndProductNameAreRejected() {
        assertThat(validator.validate(request,"{\"items\":[{\"key\":\"i0\",\"field\":\"title\",\"text\":\"DEMO-BEAN A 12 EA 2026-12-22\"}]}").translations()).isEmpty();
        assertThat(validator.validate(request,"{\"items\":[{\"key\":\"i0\",\"field\":\"content\",\"text\":\"OTHER 12 EA 2026-12-22\"}]}").translations()).isEmpty();
    }
}
