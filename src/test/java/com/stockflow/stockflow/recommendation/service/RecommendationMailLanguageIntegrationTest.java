package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.account.service.*;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.recommendation.dto.*;
import com.stockflow.stockflow.recommendation.enums.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.*;
import tools.jackson.databind.json.JsonMapper;

/** 실제 DB·Redis와 추천 AI·메일 대역으로 표시·저장·인증 계약만 확인한다. */
@SpringBootTest(properties={"stockflow.ai.enabled=false","stockflow.translation.enabled=false"})
@AutoConfigureMockMvc @ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named="RUN_RECOMMENDATION_MAIL_LANGUAGE_TESTS",matches="true")
class RecommendationMailLanguageIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate transactions;
    @Autowired ItemRepository items;
    @Autowired RecommendationSnapshotWriter writer;
    @Autowired RecommendationExplanationWriter explanationWriter;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @MockitoBean RecommendationAiClient ai;
    @MockitoBean RecommendationExecutionService execution;
    @MockitoBean VerificationMail mail;
    private final ObjectMapper json=JsonMapper.builder().build();
    private record Fixture(long owner,long store,long item,AccountPrincipal principal,String token,RecommendationResponse result) {}

    @Test void newSnapshotsKeepOnlyCompositionMetadataAndUseSavedValuesAfterItemChanges() throws Exception {
        var f=fixture(); String before=stored(f,"calculation_input");
        var details=json.readTree(stored(f,"result_details"));
        assertThat(details.propertyNames()).containsExactlyInAnyOrder("dayTypeDemands","warnings","explanation","explanationParts","explanationTemplateVersion");
        jdbc.update("UPDATE item SET base_unit='ML',name='변경된 품목' WHERE id=?",f.item());
        for(String language:List.of("ko","en","ja","zh-CN")) {
            var result=detail(f,language);
            assertThat(result.path("explanationLanguage").asText()).isEqualTo(language);
            assertThat(result.path("explanationFallback").asBoolean()).isFalse();
            assertThat(result.path("localizedExplanation").asText()).contains("42 g","31.25 g");
            assertThat(result.path("unit").asText()).isEqualTo("G");
            assertThat(result.path("explanation").asText()).isEqualTo("보존할 기본 원문");
            assertThat(result.has("explanationParts")).isFalse();
        }
        assertThat(detail(f,null).path("explanationLanguage").asText()).isEqualTo("ja");
        mvc.perform(get(path(f)).header("Authorization","Bearer "+f.token())).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].explanationLanguage").value("ja"));
        assertThat(stored(f,"calculation_input")).isEqualTo(before);
        verifyNoInteractions(ai,execution);
    }
    @ParameterizedTest @ValueSource(strings={"legacy","unknown-version","unknown-part","duplicate-part"})
    void legacyAndCorruptCompositionAlwaysFallBackWithoutWritingOrCallingAi(String mode) throws Exception {
        var f=fixture();
        switch(mode) {
            case "legacy"->jdbc.update("UPDATE recommendation_snapshot SET result_details=JSON_REMOVE(result_details,'$.explanationParts','$.explanationTemplateVersion'),ai_explanation='과거 AI 원문' WHERE id=?",f.result().id());
            case "unknown-version"->jdbc.update("UPDATE recommendation_snapshot SET result_details=JSON_SET(result_details,'$.explanationTemplateVersion','missing') WHERE id=?",f.result().id());
            case "unknown-part"->jdbc.update("UPDATE recommendation_snapshot SET result_details=JSON_SET(result_details,'$.explanationParts',JSON_ARRAY('UNKNOWN')) WHERE id=?",f.result().id());
            default->jdbc.update("UPDATE recommendation_snapshot SET result_details=JSON_SET(result_details,'$.explanationParts',JSON_ARRAY('RESULT','RESULT')) WHERE id=?",f.result().id());
        }
        String before=stored(f,"result_details");
        var result=detail(f,"zh-CN");
        assertThat(result.path("explanationFallback").asBoolean()).isTrue(); assertThat(result.path("explanationLanguage").isNull()).isTrue();
        assertThat(result.path("localizedExplanation").asText()).isEqualTo(mode.equals("legacy") ? "과거 AI 원문" : "보존할 기본 원문");
        assertThat(stored(f,"result_details")).isEqualTo(before); verifyNoInteractions(ai,execution);
    }
    @Test void newlyCalculatedAiCompositionAndOriginalAreStoredAtomicallyWithoutDuplicatingBasis() throws Exception {
        var f=fixture(); var beforeInput=stored(f,"calculation_input"); var beforeDetails=json.readTree(stored(f,"result_details"));
        var parts=List.of(RecommendationExplanationPart.RESULT,RecommendationExplanationPart.SAFETY_STOCK,RecommendationExplanationPart.SOURCE,
                RecommendationExplanationPart.DEMAND,RecommendationExplanationPart.AVAILABLE_STOCK,RecommendationExplanationPart.ORDER_RULE);
        when(execution.recommend(any(),eq(f.store()),any())).thenReturn(f.result());
        when(ai.explainWithParts(eq(f.store()),any())).thenReturn(new RecommendationAiClient.Explanation("산정 시 AI 원문",parts));
        mvc.perform(post(path(f)).param("language","en").header("Authorization","Bearer "+f.token()).contentType("application/json")
                .content("{\"itemId\":"+f.item()+",\"expectedReceiptOn\":\"2027-01-02\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.aiExplanation").value("산정 시 AI 원문"))
                .andExpect(jsonPath("$.data.explanationLanguage").value("en"));
        var after=json.readTree(stored(f,"result_details"));
        assertThat(after.path("explanationParts")).isEqualTo(json.valueToTree(parts));
        assertThat(after.path("warnings")).isEqualTo(beforeDetails.path("warnings"));
        assertThat(after.path("explanation")).isEqualTo(beforeDetails.path("explanation"));
        assertThat(stored(f,"calculation_input")).isEqualTo(beforeInput);
        assertThat(explanationWriter.save(f.principal(),f.store(),f.result(),"덮어쓰면 안 되는 원문",parts)).isFalse();
        var localized=detail(f,"en").path("localizedExplanation").asText();
        assertThat(localized.indexOf("Safety stock")).isLessThan(localized.indexOf("Calculated from"));
        verify(ai,times(1)).explainWithParts(eq(f.store()),any()); verify(execution,times(1)).recommend(any(),eq(f.store()),any());
    }
    @Test void aiFailureKeepsValidatedBasicCompositionAndOriginal() throws Exception {
        var f=fixture(); when(execution.recommend(any(),eq(f.store()),any())).thenReturn(f.result());
        String before=stored(f,"result_details");
        mvc.perform(post(path(f)).header("Authorization","Bearer "+f.token()).contentType("application/json")
                .content("{\"itemId\":"+f.item()+",\"expectedReceiptOn\":\"2027-01-02\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.explanationLanguage").value("ja"))
                .andExpect(jsonPath("$.data.aiExplanation").isEmpty());
        assertThat(stored(f,"result_details")).isEqualTo(before);
    }
    @Test void invalidRecommendationLanguageIsRejectedBeforeAnyCalculationOrAiCall() throws Exception {
        var f=fixture();
        for(String language:List.of("fr","EN","")) {
            mvc.perform(get(path(f)+"/"+f.result().id()).param("language",language).header("Authorization","Bearer "+f.token()))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("language"));
            mvc.perform(post(path(f)).param("language",language).header("Authorization","Bearer "+f.token()).contentType("application/json")
                    .content("{\"itemId\":"+f.item()+",\"expectedReceiptOn\":\"2027-01-02\"}"))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(ai,execution);
    }
    @ParameterizedTest @ValueSource(strings={"ko","en","ja","zh-CN","omitted"})
    void signupLanguageIsForwardedWhileExactCodeConfirmationAndCooldownRemainUnchanged(String language) throws Exception {
        String email=UUID.randomUUID()+"@example.test";
        String body="{\"email\":\""+email+"\""+(language.equals("omitted") ? "" : ",\"language\":\""+language+"\"")+"}";
        var response=mvc.perform(post("/api/auth/owners/email-verifications").contentType("application/json").content(body))
                .andExpect(status().isAccepted()).andReturn();
        String id=json.readTree(response.getResponse().getContentAsString()).path("data").path("verificationId").asText();
        var code=ArgumentCaptor.forClass(String.class); verify(mail).send(eq(email),code.capture(),eq(language.equals("omitted") ? "ko" : language));
        assertThat(code.getValue()).matches("[0-9]{6}");
        mvc.perform(post("/api/auth/owners/email-verifications").contentType("application/json").content("{\"email\":\""+email+"\",\"language\":\"ja\"}"))
                .andExpect(status().isTooManyRequests());
        verify(mail,times(1)).send(eq(email),anyString(),anyString());
        mvc.perform(post("/api/auth/owners/email-verifications/"+id+"/confirm").contentType("application/json").content("{\"code\":\""+code.getValue()+"\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.verificationToken").isString());
    }
    @ParameterizedTest @ValueSource(strings={"null","\"\"","\"fr\"","1","{}"})
    void explicitlyInvalidSignupLanguageNeverConsumesMailOrCooldown(String value) throws Exception {
        String email=UUID.randomUUID()+"@example.test";
        mvc.perform(post("/api/auth/owners/email-verifications").contentType("application/json")
                .content("{\"email\":\""+email+"\",\"language\":"+value+"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(mail);
        mvc.perform(post("/api/auth/owners/email-verifications").contentType("application/json").content("{\"email\":\""+email+"\"}"))
                .andExpect(status().isAccepted());
    }
    @Test void unknownSignupFieldsAreRejected() throws Exception {
        mvc.perform(post("/api/auth/owners/email-verifications").contentType("application/json")
                .content("{\"email\":\"demo@example.test\",\"language\":\"en\",\"unknown\":true}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        verifyNoInteractions(mail);
    }
    private Fixture fixture() {
        String email=UUID.randomUUID()+"@example.test";
        jdbc.update("INSERT INTO owner(email,signup_method,password_hash,display_name,preferred_language,created_at,updated_at) VALUES (?,'EMAIL','hash','합성 점주','ja',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",email);
        long owner=jdbc.queryForObject("SELECT id FROM owner WHERE email=?",Long.class,email); String order=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO payment(owner_id,provider_code,request_key,merchant_order_id,amount,status,requested_at,approved_at) VALUES (?,'KAKAOPAY',?,?,9900,'APPROVED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",owner,order,order);
        long payment=jdbc.queryForObject("SELECT id FROM payment WHERE merchant_order_id=?",Long.class,order);
        jdbc.update("INSERT INTO entitlement(owner_id,payment_id,acquired_at,starts_at,expires_at) VALUES (?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)-INTERVAL 1 DAY,UTC_TIMESTAMP(6)+INTERVAL 29 DAY)",owner,payment);
        jdbc.update("INSERT INTO store(owner_id,name,created_at,updated_at) VALUES (?,'합성 점포',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",owner);
        long store=jdbc.queryForObject("SELECT id FROM store WHERE owner_id=?",Long.class,owner);
        jdbc.update("INSERT INTO item(store_id,name,base_unit,item_kind,created_at,updated_at) VALUES (?,'합성 품목','G','INGREDIENT',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",store);
        long item=jdbc.queryForObject("SELECT id FROM item WHERE store_id=?",Long.class,store);
        var principal=sessions.start(owner,AccountRole.OWNER).principal(); String token=tokens.issue(principal).accessToken();
        var example=RecommendationLanguageTest.example(42,RecommendationDataSource.AREA_REFERENCE);
        var result=transactions.execute(status->writer.save(items.findById(item).orElseThrow(),OffsetDateTime.now(ZoneOffset.UTC),LocalDate.of(2027,1,2),YearMonth.of(2027,1),
                new RecommendationSnapshotWriter.Result(42,RecommendationSource.AREA_REFERENCE,example.calculation(),example.dayTypeDemands(),example.warnings(),example.explanation())));
        return new Fixture(owner,store,item,principal,token,result);
    }
    private String path(Fixture f) { return "/api/stores/"+f.store()+"/recommendations"; }
    private JsonNode detail(Fixture f,String language) throws Exception {
        var request=get(path(f)+"/"+f.result().id()).header("Authorization","Bearer "+f.token());
        if(language!=null) request.param("language",language);
        return json.readTree(mvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).path("data");
    }
    private String stored(Fixture f,String column) { return jdbc.queryForObject("SELECT "+column+" FROM recommendation_snapshot WHERE id=?",String.class,f.result().id()); }
}
