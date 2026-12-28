package com.stockflow.stockflow._core.error;

import static org.assertj.core.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import tools.jackson.databind.json.JsonMapper;

/** 오류 상태·기존 메시지·필드 정보와 선택적 번역 메타데이터의 호환성을 확인한다. */
class MultilingualErrorContractTest {
    private final JsonMapper json=JsonMapper.builder().build();

    @Test
    void allPublicErrorsKeepLegacyFieldsAndOnlyStaticTranslationMetadata() {
        MDC.put("traceId","language-error-trace");
        try {
            for(ErrorCode code:ErrorCode.values()) {
                var value=json.valueToTree(ApiResponse.failure(code,List.of()));
                assertThat(value.path("status").asInt()).isEqualTo(code.status());
                assertThat(value.path("code").asText()).isEqualTo(code.name());
                assertThat(value.path("message").asText()).isEqualTo(code.message());
                assertThat(value.path("traceId").asText()).isEqualTo("language-error-trace");
                assertThat(value.path("messageKey").asText()).isNotBlank();
                assertThat(value.path("messageArgs").isObject()).isTrue();
                assertThat(value.path("messageArgs").isEmpty()).isTrue();
                assertThat(value.path("data").isNull()).isTrue();
            }
        } finally { MDC.remove("traceId"); }
    }

    @Test
    void customMessagesAreNotMislabeledWithAnotherMessageKey() {
        var custom=json.valueToTree(new ApiResponse<Void>(500,"INTERNAL_ERROR","문의해주세요.",null,List.of(),"trace"));
        assertThat(custom.path("message").asText()).isEqualTo("문의해주세요.");
        assertThat(custom.has("messageKey")).isFalse();
        var field=json.valueToTree(new ApiResponse.FieldError("password",FieldErrorCode.OUT_OF_RANGE,
                "비밀번호는 8자 이상, UTF-8로 72바이트 이하여야 합니다."));
        assertThat(field.path("field").asText()).isEqualTo("password");
        assertThat(field.path("code").asText()).isEqualTo("OUT_OF_RANGE");
        assertThat(field.has("messageKey")).isFalse();
        assertThat(field.path("messageArgs").isEmpty()).isTrue();
    }

    @Test
    void newlyCreatedOwnerAndStaffAccountsDefaultToKorean() {
        var owner=com.stockflow.stockflow.account.entity.Owner.directSignup("test@example.test","점주","hash");
        var social=com.stockflow.stockflow.account.entity.Owner.socialSignup("social@example.test","점주",
                com.stockflow.stockflow.account.enums.SignupMethod.GOOGLE);
        assertThat(owner.getPreferredLanguage()).isEqualTo("ko");
        assertThat(social.getPreferredLanguage()).isEqualTo("ko");
        assertThat(com.stockflow.stockflow.account.entity.Staff.create(owner,"staff","점원","hash").getPreferredLanguage())
                .isEqualTo("ko");
    }
}
