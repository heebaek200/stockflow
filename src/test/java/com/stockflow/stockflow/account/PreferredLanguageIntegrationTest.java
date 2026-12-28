package com.stockflow.stockflow.account;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.account.repository.OwnerRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

/** 전용 MySQL·Redis에서 기존 인증을 그대로 통과해 본인 언어와 오류 계약을 확인한다. */
@SpringBootTest(properties="stockflow.ai.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named="RUN_LANGUAGE_INTEGRATION",matches="true")
class PreferredLanguageIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired PasswordEncoder passwords;
    @Autowired ObjectMapper json;
    @MockitoSpyBean OwnerRepository owners;
    private static final String PASSWORD="language-test-password";

    @Test
    void ownerPreferencePersistsAcrossSessionsWithoutChangingOtherAccounts() throws Exception {
        long owner=owner();
        long other=owner();
        String token=ownerToken(owner);
        me(token).andExpect(status().isOk()).andExpect(jsonPath("$.data.preferredLanguage").value("ko"))
                .andExpect(jsonPath("$.data.accountId").value(owner))
                .andExpect(jsonPath("$.data.role").value("OWNER"))
                .andExpect(jsonPath("$.data.ownerContext").isMap());
        for(String language:new String[]{"en","ja","zh-CN","ko","en","en"}) {
            update(token,"{\"preferredLanguage\":\""+language+"\"}")
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.preferredLanguage").value(language));
            me(token).andExpect(jsonPath("$.data.preferredLanguage").value(language));
        }
        assertThat(jdbc.queryForObject("SELECT preferred_language FROM owner WHERE id=?",String.class,other)).isEqualTo("ko");
        String email=jdbc.queryForObject("SELECT email FROM owner WHERE id=?",String.class,owner);
        var login=mvc.perform(post("/api/auth/owners/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("email",email,"password",PASSWORD))))
                .andExpect(status().isOk()).andReturn();
        String newToken=json.readTree(login.getResponse().getContentAsString()).path("data").path("accessToken").asText();
        me(newToken).andExpect(jsonPath("$.data.preferredLanguage").value("en"));
    }

    @Test
    void staffPreferenceDoesNotChangeOwnerPermissionsOrAuthenticationVersion() throws Exception {
        long owner=owner();
        long member=staff(owner);
        String token=tokens.issue(sessions.startStaff(member,0).principal()).accessToken();
        me(token).andExpect(status().isOk()).andExpect(jsonPath("$.data.preferredLanguage").value("ko"));
        update(token,"{\"preferredLanguage\":\"zh-CN\"}").andExpect(status().isOk());
        me(token).andExpect(jsonPath("$.data.preferredLanguage").value("zh-CN"))
                .andExpect(jsonPath("$.data.role").value("STAFF"))
                .andExpect(jsonPath("$.data.staffContext.canViewDashboard").value(true))
                .andExpect(jsonPath("$.data.staffContext.canCorrectReceipt").value(false));
        assertThat(jdbc.queryForObject("SELECT auth_version FROM staff WHERE id=?",Long.class,member)).isZero();
        assertThat(jdbc.queryForObject("SELECT preferred_language FROM owner WHERE id=?",String.class,owner)).isEqualTo("ko");
        me(tokens.issue(sessions.startStaff(member,0).principal()).accessToken())
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.preferredLanguage").value("zh-CN"));
        String loginId=jdbc.queryForObject("SELECT login_id FROM staff WHERE id=?",String.class,member);
        var login=mvc.perform(post("/api/auth/staff/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("loginId",loginId,"password",PASSWORD))))
                .andExpect(status().isOk()).andReturn();
        me(json.readTree(login.getResponse().getContentAsString()).path("data").path("accessToken").asText())
                .andExpect(jsonPath("$.data.preferredLanguage").value("zh-CN"));
        jdbc.update("UPDATE staff SET deleted_at=UTC_TIMESTAMP(6),auth_version=auth_version+1 WHERE id=?",member);
        update(token,"{\"preferredLanguage\":\"en\"}").andExpect(status().isUnauthorized());
        assertThat(jdbc.queryForObject("SELECT preferred_language FROM staff WHERE id=?",String.class,member)).isEqualTo("zh-CN");
    }

    @Test
    void refreshKeepsPreferenceAndExistingOriginPolicy() throws Exception {
        long owner=owner();
        var login=sessions.start(owner,AccountRole.OWNER);
        String token=tokens.issue(login.principal()).accessToken();
        update(token,"{\"preferredLanguage\":\"ja\"}").andExpect(status().isOk());
        var cookie=new jakarta.servlet.http.Cookie("stockflow_refresh",login.refreshCookie());
        mvc.perform(post("/api/auth/refresh").cookie(cookie)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))
                .andExpect(jsonPath("$.message").value("접근 권한이 없습니다."));
        var refreshed=mvc.perform(post("/api/auth/refresh").cookie(cookie)
                .header("Origin",System.getenv("APP_ORIGIN"))).andExpect(status().isOk()).andReturn();
        String newToken=json.readTree(refreshed.getResponse().getContentAsString()).path("data").path("accessToken").asText();
        me(newToken).andExpect(status().isOk()).andExpect(jsonPath("$.data.preferredLanguage").value("ja"));
    }

    @Test
    void validatesExactLanguageValuesAndNeverUsesBodyAccountIdentity() throws Exception {
        long owner=owner();
        long other=owner();
        String token=ownerToken(owner);
        for(String value:new String[]{"EN","zh-cn","zh_CN"," ko","ko ","fr","PRIVATE_EMAIL_CANARY"}) {
            update(token,json.writeValueAsString(java.util.Map.of("preferredLanguage",value)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("preferredLanguage"))
                    .andExpect(jsonPath("$.errors[0].code").value("INVALID_VALUE"))
                    .andExpect(jsonPath("$.errors[0].messageKey").value("account.language.unsupported"))
                    .andExpect(jsonPath("$.errors[0].messageArgs").isEmpty());
        }
        for(String body:new String[]{"{}","{\"preferredLanguage\":null}","{\"preferredLanguage\":\"\"}","{\"preferredLanguage\":\"  \"}"}) {
            update(token,body).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].code").value("REQUIRED"));
        }
        for(String body:new String[]{"null","[]","{","{\"preferredLanguage\":1}","{\"preferredLanguage\":true}",
                "{\"preferredLanguage\":[]}","{\"preferredLanguage\":{}}",
                "{\"preferredLanguage\":\"en\",\"accountId\":"+other+"}",
                "{\"preferredLanguage\":\"en\",\"role\":\"STAFF\"}",
                "{\"preferredLanguage\":\"en\",\"preferredLanguage\":\"ja\"}","{\"preferredLanguage\":\"en\"} {}"}) {
            update(token,body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        assertThat(jdbc.queryForObject("SELECT preferred_language FROM owner WHERE id=?",String.class,owner)).isEqualTo("ko");
        assertThat(jdbc.queryForObject("SELECT preferred_language FROM owner WHERE id=?",String.class,other)).isEqualTo("ko");
    }

    @Test
    void authenticationAndStorageErrorsKeepExistingStatusAndMessages() throws Exception {
        mvc.perform(put("/api/auth/me/preferred-language").contentType(MediaType.APPLICATION_JSON)
                .content("{\"preferredLanguage\":\"en\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value("로그인이 필요합니다."))
                .andExpect(jsonPath("$.messageKey").value("auth.login.required"));
        long owner=owner();
        var login=sessions.start(owner,AccountRole.OWNER);
        String token=tokens.issue(login.principal()).accessToken();
        sessions.revoke(login.principal());
        update(token,"{\"preferredLanguage\":\"en\"}").andExpect(status().isUnauthorized());
        org.mockito.Mockito.doThrow(new org.springframework.dao.DataAccessResourceFailureException("PRIVATE_DB_CANARY"))
                .when(owners).updatePreferredLanguage(owner,"en");
        var response=update(ownerToken(owner),"{\"preferredLanguage\":\"en\"}")
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.message").value("요청을 처리하는 중 오류가 발생했습니다."))
                .andExpect(jsonPath("$.messageArgs").isEmpty()).andReturn();
        assertThat(response.getResponse().getContentAsString()).doesNotContain("PRIVATE_DB_CANARY");
    }

    @Test
    void validationMetadataDoesNotExposeRejectedEmailOrPassword() throws Exception {
        var response=mvc.perform(post("/api/auth/owners/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"PRIVATE_EMAIL_CANARY\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.message").value("입력값을 확인해 주세요."))
                .andExpect(jsonPath("$.traceId").isNotEmpty()).andReturn();
        var body=json.readTree(response.getResponse().getContentAsString());
        assertThat(body.path("messageArgs").isObject()).isTrue();
        for(var field:body.path("errors")) {
            assertThat(field.path("message").asText()).isEqualTo("입력값을 확인해 주세요.");
            assertThat(field.path("messageKey").asText()).isEqualTo("validation.checkInput");
            assertThat(field.path("messageArgs").isEmpty()).isTrue();
        }
        assertThat(body.toString()).doesNotContain("PRIVATE_EMAIL_CANARY");
    }

    private ResultActions update(String token,String body) throws Exception {
        return mvc.perform(put("/api/auth/me/preferred-language").header("Authorization","Bearer "+token)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
    private ResultActions me(String token) throws Exception {
        return mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+token));
    }
    private String ownerToken(long owner) { return tokens.issue(sessions.start(owner,AccountRole.OWNER).principal()).accessToken(); }
    private long owner() {
        String email=UUID.randomUUID()+"@example.test";
        jdbc.update("INSERT INTO owner(email,signup_method,password_hash,display_name,created_at,updated_at) VALUES (?,'EMAIL',?,'언어 검증 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",email,passwords.encode(PASSWORD));
        return jdbc.queryForObject("SELECT id FROM owner WHERE email=?",Long.class,email);
    }
    private long staff(long owner) {
        String login=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO store(owner_id,name,created_at,updated_at) VALUES (?,'언어 검증 점포',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",owner);
        long store=jdbc.queryForObject("SELECT id FROM store WHERE owner_id=?",Long.class,owner);
        jdbc.update("INSERT INTO staff(owner_id,login_id,password_hash,display_name,created_at,updated_at) VALUES (?,?,?,'언어 검증 점원',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",owner,login,passwords.encode(PASSWORD));
        long member=jdbc.queryForObject("SELECT id FROM staff WHERE login_id=?",Long.class,login);
        jdbc.update("INSERT INTO staff_assignment(staff_id,store_id,can_view_dashboard,can_correct_receipt,created_at,updated_at) VALUES (?,?,true,false,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",member,store);
        return member;
    }
}
