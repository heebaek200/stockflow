package com.stockflow.stockflow.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow.account.security.*;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.ObjectMapper;

/** 전용 MySQL·Redis에서 계정 수명과 로그인 세션의 연결을 검증한다. */
@SpringBootTest
@ActiveProfiles("ci")
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class AccountSessionIntegrationTest {
    @Autowired JdbcTemplate db;
    @Autowired StringRedisTemplate redis;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired AuthSettings settings;
    @Autowired Environment environment;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired PasswordEncoder passwords;
    private final String password = UUID.randomUUID().toString();

    @ParameterizedTest
    @EnumSource(AccountRole.class)
    void expiredAccessTokenRecoversOnlyTheSameAccount(AccountRole role) throws Exception {
        long id = create(role, null, "기존");
        var login = sessions.start(id, role);
        var earlier = new AccessTokens(settings, Clock.offset(Clock.systemUTC(), Duration.ofMinutes(-16)), environment);
        unauthorized(me(earlier.issue(login.principal()).accessToken()));
        verifyAccount(renew(new Cookie("stockflow_refresh", login.refreshCookie())), role, id, "기존");
    }

    @ParameterizedTest
    @EnumSource(AccountRole.class)
    void previousLoginIsRejectedBeforeAndAfterIdReuse(AccountRole role) throws Exception {
        long id = create(role, null, "기존");
        var absent = sessions.start(id, role);
        var reused = sessions.start(id, role);
        String previous = tokens.issue(reused.principal()).accessToken();
        verifyAccount(previous, role, id, "기존");

        // 이 테스트가 만든 행만 교체하고 Redis 세션과 점원 초기 인증 버전은 유지한다.
        if (role == AccountRole.STAFF) {
            db.update("DELETE FROM staff_assignment WHERE staff_id = ?", id);
            assertThat(db.update("DELETE FROM staff WHERE id = ?", id)).isOne();
        } else {
            assertThat(db.update("DELETE FROM owner WHERE id = ?", id)).isOne();
        }
        reject(absent, tokens.issue(absent.principal()).accessToken());
        assertThat(create(role, id, "신규")).isEqualTo(id);
        reject(reused, previous);
        verifyLoginAndRefresh(role, id, "신규");
    }

    @ParameterizedTest
    @EnumSource(AccountRole.class)
    void sessionWithoutUuidRequiresNewLogin(AccountRole role) throws Exception {
        long id = create(role, null, "기존");
        var login = sessions.start(id, role);
        assertThat(redis.opsForHash().delete(key(login), "accountUuid")).isOne();
        reject(login, tokens.issue(login.principal()).accessToken());
        verifyLoginAndRefresh(role, id, "기존");
    }

    private String key(LoginSessions.Login login) {
        return "stockflow:login:" + login.principal().sessionId();
    }

    private void reject(LoginSessions.Login login, String jwt) throws Exception {
        assertThat(redis.hasKey(key(login))).isTrue();
        unauthorized(me(jwt));
        unauthorized(refresh(new Cookie("stockflow_refresh", login.refreshCookie()))
                .andExpect(header().doesNotExist("Set-Cookie")));
    }

    private void unauthorized(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    private void verifyAccount(String jwt, AccountRole role, long id, String name) throws Exception {
        me(jwt).andExpect(status().isOk()).andExpect(jsonPath("$.data.role").value(role.name()))
                .andExpect(jsonPath("$.data.accountId").value(id))
                .andExpect(jsonPath("$.data.displayName").value(name));
    }

    private ResultActions me(String jwt) throws Exception {
        return mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + jwt));
    }

    private void verifyLoginAndRefresh(AccountRole role, long id, String name) throws Exception {
        boolean owner = role == AccountRole.OWNER;
        String identifier = db.queryForObject(owner
                ? "SELECT email FROM owner WHERE id = ?"
                : "SELECT login_id FROM staff WHERE id = ?", String.class, id);
        var credentials = Map.of(owner ? "email" : "loginId", identifier, "password", password);
        var response = mvc.perform(post(owner ? "/api/auth/owners/login" : "/api/auth/staff/login")
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(credentials)))
                .andExpect(status().isOk()).andExpect(cookie().exists("stockflow_refresh"))
                .andReturn().getResponse();
        String token = json.readTree(response.getContentAsByteArray()).get("data").get("accessToken").asString();
        verifyAccount(token, role, id, name);
        verifyAccount(renew(response.getCookie("stockflow_refresh")), role, id, name);
    }

    private ResultActions refresh(Cookie cookie) throws Exception {
        return mvc.perform(post("/api/auth/refresh").header("Origin", settings.origin().toString())
                .cookie(cookie));
    }

    private String renew(Cookie cookie) throws Exception {
        var response = refresh(cookie).andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).get("data").get("accessToken").asString();
    }

    private long create(AccountRole role, Long id, String name) {
        String email = UUID.randomUUID() + "@example.test";
        String hash = passwords.encode(password);
        db.update("""
                INSERT INTO owner (id, email, signup_method, password_hash, display_name, created_at, updated_at)
                VALUES (?, ?, 'EMAIL', ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, role == AccountRole.OWNER && id != null ? id : OwnerFixture.nextId(db), email, hash, name);
        long owner = db.queryForObject("SELECT id FROM owner WHERE email = ?", Long.class, email);
        if (role == AccountRole.OWNER) return owner;

        db.update("INSERT INTO store (owner_id, name, created_at, updated_at) VALUES (?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))", owner, name);
        long store = db.queryForObject("SELECT id FROM store WHERE owner_id = ?", Long.class, owner);
        String login = UUID.randomUUID().toString();
        db.update("""
                INSERT INTO staff (id, owner_id, login_id, password_hash, display_name, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, id, owner, login, hash, name);
        long staff = db.queryForObject("SELECT id FROM staff WHERE login_id = ?", Long.class, login);
        db.update("""
                INSERT INTO staff_assignment (staff_id, store_id, can_view_dashboard, can_correct_receipt, created_at, updated_at)
                VALUES (?, ?, TRUE, FALSE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, staff, store);
        return staff;
    }
}
