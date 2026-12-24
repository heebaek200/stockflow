package com.stockflow.stockflow.account;


import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.servlet.http.Cookie;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow.account.security.*;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.CountDownLatch;
import java.util.UUID;
import org.springframework.test.web.servlet.MvcResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** 전용 MySQL·Redis에서 점원 계정의 공개 API 계약을 검증한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("ci")
@org.springframework.context.annotation.Import(StaffAccountIntegrationTest.StoreProbe.class)
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class StaffAccountIntegrationTest {
    @Autowired com.stockflow.stockflow.account.service.StaffEntitlementAccess entitlementAccess;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.stockflow.stockflow.billing.repository.EntitlementRepository entitlementRepository;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired ObjectMapper json;
    @Autowired AuthSettings authSettings;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;
    @Autowired com.stockflow.stockflow.account.service.StaffService staffService;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.stockflow.stockflow.account.security.AccountAuthentication authentication;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    org.springframework.data.redis.core.StringRedisTemplate redis;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    PasswordEncoder creationPasswords;
    private static final String PASSWORD = "valid-password-123";

    @org.junit.jupiter.params.ParameterizedTest(name = "이용권 {0} 상태에서 점원 관리와 인증 정책")
    @org.junit.jupiter.params.provider.ValueSource(strings = {"미구매", "만료", "환불", "조회 장애"})
    void inactiveEntitlementRejectsManagementWithoutRevokingExistingLogin(String state) throws Exception {
        assertThat(org.springframework.aop.support.AopUtils.getTargetClass(entitlementAccess))
                .isEqualTo(com.stockflow.stockflow.account.service.StaffEntitlementAccessAdapter.class);
        long owner = owner();
        long member = member(owner);
        long store = jdbc.queryForObject("SELECT store_id FROM staff_assignment WHERE staff_id=?", Long.class, member);
        String loginId = jdbc.queryForObject("SELECT login_id FROM staff WHERE id=?", String.class, member);
        String manager = ownerToken(owner);
        MvcResult login = loginResult(loginId, PASSWORD);
        String access = json.readTree(login.getResponse().getContentAsString()).get("data").get("accessToken").asString();
        Cookie refresh = login.getResponse().getCookie("stockflow_refresh");
        mvc.perform(get("/api/issue27-test/stores/" + store).header("Authorization", "Bearer " + access)).andExpect(status().isOk());
        if (state.equals("미구매")) jdbc.update("DELETE FROM entitlement WHERE owner_id=?", owner);
        if (state.equals("만료")) jdbc.update("UPDATE entitlement SET expires_at=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND WHERE owner_id=?", owner);
        if (state.equals("환불")) {
            String key = UUID.randomUUID().toString();
            jdbc.update("INSERT INTO refund(payment_id,request_key,portone_idempotency_key,amount,status,requested_at,resolved_at) SELECT payment_id,?,?,9900,'SUCCEEDED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6) FROM entitlement WHERE owner_id=?", key, key, owner);
        }
        boolean outage = state.equals("조회 장애");
        if (outage) org.mockito.Mockito.doThrow(new org.springframework.dao.DataAccessResourceFailureException("이용권 조회 장애 주입"))
                .when(entitlementRepository).existsActiveUnrefundedByOwnerId(org.mockito.ArgumentMatchers.eq(owner), org.mockito.ArgumentMatchers.any());
        String rejected = "거절-" + UUID.randomUUID();
        int expected = outage ? 500 : 403;
        String code = outage ? "INTERNAL_ERROR" : "ENTITLEMENT_REQUIRED";
        try {
            mvc.perform(get("/api/issue27-test/stores/" + store).header("Authorization", "Bearer " + access))
                    .andExpect(status().is(expected)).andExpect(jsonPath("$.code").value(outage ? code : "ACCESS_DENIED"));
            create(manager, store, rejected, PASSWORD).andExpect(status().is(expected)).andExpect(jsonPath("$.code").value(code));
            mvc.perform(put("/api/staff/" + member + "/password").header("Authorization", "Bearer " + manager)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"newPassword\":\"reset-password\"}"))
                    .andExpect(status().is(expected)).andExpect(jsonPath("$.code").value(code));
            mvc.perform(delete("/api/staff/" + member).header("Authorization", "Bearer " + manager))
                    .andExpect(status().is(expected)).andExpect(jsonPath("$.code").value(code));
            mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + access))
                    .andExpect(status().is(outage ? 500 : 200));
            if (!outage) {
                mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + access))
                        .andExpect(jsonPath("$.data.entitlementActive").value(false));
            }
        } finally { org.mockito.Mockito.reset(entitlementRepository); }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff WHERE login_id=?", Long.class, rejected)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff_assignment WHERE store_id=?", Long.class, store)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff_assignment_event e JOIN staff_assignment a ON a.id=e.assignment_id WHERE a.staff_id=?", Long.class, member)).isZero();
        assertThat(jdbc.queryForObject("SELECT auth_version FROM staff WHERE id=? AND deleted_at IS NULL", Long.class, member)).isZero();
        assertThat(passwords.matches(PASSWORD, jdbc.queryForObject("SELECT password_hash FROM staff WHERE id=?", String.class, member))).isTrue();
        MvcResult renewed = mvc.perform(post("/api/auth/refresh").header("Origin", authSettings.origin().toString()).cookie(refresh))
                .andExpect(status().isOk()).andReturn();
        Cookie renewedRefresh = renewed.getResponse().getCookie("stockflow_refresh");
        login(loginId, PASSWORD);
        mvc.perform(put("/api/staff/me/password").header("Authorization", "Bearer " + access)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("currentPassword", PASSWORD, "newPassword", "changed-password"))))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + access)).andExpect(status().isUnauthorized());
        assertRefreshRejected(renewedRefresh);
        login(loginId, "changed-password");
    }

    /** 업무 API를 추가하지 않고 실제 인증 필터와 공통 점포 접근 검사를 연결한다. */
    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    @org.springframework.web.bind.annotation.RestController
    static class StoreProbe {
        private final com.stockflow.stockflow.account.service.StoreAuthorization authorization;
        StoreProbe(com.stockflow.stockflow.account.service.StoreAuthorization authorization) { this.authorization = authorization; }
        @org.springframework.web.bind.annotation.GetMapping("/api/issue27-test/stores/{storeId}")
        Object read(@org.springframework.security.core.annotation.AuthenticationPrincipal AccountPrincipal principal,
                @org.springframework.web.bind.annotation.PathVariable long storeId) {
            return authorization.require(principal, storeId, com.stockflow.stockflow.account.service.StoreAuthorization.Permission.STORE_READ);
        }
    }

    @Test
    void ownerCreatesStaffWithAssignmentAndInitialHistory() throws Exception {
        long owner = owner();
        long store = store(owner);
        String login = "staff-" + UUID.randomUUID();
        String token = tokens.issue(sessions.start(owner, AccountRole.OWNER).principal()).accessToken();
        mvc.perform(post("/api/staff").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("""
                {"storeId":%d,"loginId":"%s","displayName":"점원","password":"%s",
                 "canViewDashboard":true,"canCorrectReceipt":false}
                """.formatted(store, login, PASSWORD)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.loginId").value(login));
        long member = jdbc.queryForObject("SELECT id FROM staff WHERE login_id=?", Long.class, login);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff_assignment WHERE staff_id=?", Long.class, member)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff_assignment_event e JOIN staff_assignment a ON a.id=e.assignment_id WHERE a.staff_id=?", Long.class, member)).isEqualTo(1);
        String access = login(login, PASSWORD).get("accessToken").asString();
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + access))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accountId").value(member))
                .andExpect(jsonPath("$.data.role").value("STAFF"))
                .andExpect(jsonPath("$.data.entitlementActive").value(true))
                .andExpect(jsonPath("$.data.staffContext.storeId").value(store))
                .andExpect(jsonPath("$.data.staffContext.canViewDashboard").value(true))
                .andExpect(jsonPath("$.data.staffContext.canCorrectReceipt").value(false));
    }

    @Test void passwordChangeRejectsWrongPasswordAndRevokesAllPreviousLogins() throws Exception {
        long owner = owner();
        long member = member(owner);
        String loginId = jdbc.queryForObject("SELECT login_id FROM staff WHERE id=?", String.class, member);
        JsonNode first = login(loginId, PASSWORD);
        JsonNode second = login(loginId, PASSWORD);
        String access = first.get("accessToken").asString();
        mvc.perform(put("/api/staff/me/password").header("Authorization", "Bearer " + access)
                .contentType(MediaType.APPLICATION_JSON).content("{\"currentPassword\":\"wrong\",\"newPassword\":\"changed-password\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CURRENT_PASSWORD_INVALID"));
        mvc.perform(put("/api/staff/me/password").header("Authorization", "Bearer " + access)
                .contentType(MediaType.APPLICATION_JSON).content("{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"changed-password\"}"))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
        for (String old : java.util.List.of(access, second.get("accessToken").asString())) {
            mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + old)).andExpect(status().isUnauthorized());
        }
        assertThat(jdbc.queryForObject("SELECT auth_version FROM staff WHERE id=?", Long.class, member)).isEqualTo(1);
        login(loginId, "changed-password");
        mvc.perform(post("/api/auth/staff/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"" + loginId + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test void resetAndDeletePreserveHistoryAndRejectDeletedLoginIdReuse() throws Exception {
        long owner = owner();
        long member = member(owner);
        String ownerToken = ownerToken(owner);
        String loginId = jdbc.queryForObject("SELECT login_id FROM staff WHERE id=?", String.class, member);
        MvcResult previousLogin = loginResult(loginId, PASSWORD);
        String previous = json.readTree(previousLogin.getResponse().getContentAsString()).get("data").get("accessToken").asString();
        Cookie previousRefresh = previousLogin.getResponse().getCookie("stockflow_refresh");
        assertThat(previousRefresh).isNotNull();
        mvc.perform(put("/api/staff/" + member + "/password").header("Authorization", "Bearer " + ownerToken)
                .contentType(MediaType.APPLICATION_JSON).content("{\"newPassword\":\"reset-password\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + previous)).andExpect(status().isUnauthorized());
        assertRefreshRejected(previousRefresh);
        MvcResult latestLogin = loginResult(loginId, "reset-password");
        String latest = json.readTree(latestLogin.getResponse().getContentAsString()).get("data").get("accessToken").asString();
        Cookie latestRefresh = latestLogin.getResponse().getCookie("stockflow_refresh");
        assertThat(latestRefresh).isNotNull();
        long assignment = jdbc.queryForObject("SELECT id FROM staff_assignment WHERE staff_id=?", Long.class, member);
        jdbc.update("INSERT INTO staff_assignment_event(assignment_id,occurred_at,actor_type,actor_staff_id,current_permissions) VALUES (?,UTC_TIMESTAMP(6),'STAFF',?,JSON_OBJECT('assignmentActive',true,'canViewDashboard',true,'canCorrectReceipt',false))", assignment, member);
        mvc.perform(delete("/api/staff/" + member).header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + latest)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/issue27-test/stores/" + jdbc.queryForObject("SELECT store_id FROM staff_assignment WHERE staff_id=?", Long.class, member))
                .header("Authorization", "Bearer " + latest)).andExpect(status().isUnauthorized());
        assertRefreshRejected(latestRefresh);
        assertThat(jdbc.queryForObject("SELECT auth_version FROM staff WHERE id=?", Long.class, member)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT can_view_dashboard OR can_correct_receipt FROM staff_assignment WHERE staff_id=?", Boolean.class, member)).isFalse();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff_assignment WHERE staff_id=? AND deleted_at IS NOT NULL", Long.class, member)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff_assignment_event WHERE actor_staff_id=?", Long.class, member)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff_assignment_event WHERE assignment_id=?", Long.class, assignment)).isEqualTo(2);
        mvc.perform(delete("/api/staff/" + member).header("Authorization", "Bearer " + ownerToken)).andExpect(status().isNotFound());
        create(ownerToken, jdbc.queryForObject("SELECT store_id FROM staff_assignment WHERE id=?", Long.class, assignment), loginId, PASSWORD)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STAFF_LOGIN_ID_DUPLICATE"));
        mvc.perform(post("/api/auth/staff/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"loginId\":\"" + loginId + "\",\"password\":\"reset-password\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test void ownerScopeAndEntitlementFailuresLeaveNoAccountOrAssignment() throws Exception {
        long owner = owner();
        long foreignOwner = owner();
        long foreignStore = store(foreignOwner);
        String name = "rejected-" + UUID.randomUUID();
        create(ownerToken(owner), foreignStore, name, PASSWORD).andExpect(status().isNotFound());
        long ownStore = store(owner);
        jdbc.update("DELETE FROM entitlement WHERE owner_id=?", owner);
        create(ownerToken(owner), ownStore, name, PASSWORD).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff WHERE login_id=?", Long.class, name)).isZero();
    }

    @Test void dbComparisonAndPasswordByteLimitsArePreserved() throws Exception {
        long owner = owner();
        long store = store(owner);
        String id = "MixedCase-" + UUID.randomUUID();
        String token = ownerToken(owner);
        create(token, store, id, PASSWORD).andExpect(status().isCreated());
        create(token, store, id.toLowerCase(java.util.Locale.ROOT), PASSWORD).andExpect(status().isConflict());
        login(id.toLowerCase(java.util.Locale.ROOT), PASSWORD);
        create(token, store, "emoji-" + UUID.randomUUID(), "😀".repeat(8)).andExpect(status().isCreated());
        create(token, store, "long-" + UUID.randomUUID(), "가".repeat(25)).andExpect(status().isBadRequest());
        create(token, store, "short-" + UUID.randomUUID(), "😀".repeat(7)).andExpect(status().isBadRequest());
    }

    @Test void historyInsertFailureRollsBackAccountAndAssignment() throws Exception {
        long owner = owner();
        long store = store(owner);
        String id = UUID.randomUUID().toString();
        jdbc.execute("ALTER TABLE staff_assignment_event ADD CONSTRAINT issue27_reject_event CHECK (actor_owner_id <> " + owner + ")");
        try {
            create(ownerToken(owner), store, id, PASSWORD).andExpect(status().isInternalServerError());
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff WHERE login_id=?", Long.class, id)).isZero();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff_assignment WHERE store_id=?", Long.class, store)).isZero();
        } finally { jdbc.execute("ALTER TABLE staff_assignment_event DROP CHECK issue27_reject_event"); }
    }

    @Test void rollbackKeepsPasswordVersionAndBothTokensValid() throws Exception {
        long owner = owner();
        long member = member(owner);
        LoginSessions.Login login = sessions.start(member, AccountRole.STAFF);
        LoginSessions.Login manager = sessions.start(owner, AccountRole.OWNER);
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            staffService.resetPassword(manager.principal(), member, "rolled-back-password");
            status.setRollbackOnly();
        });
        assertThat(jdbc.queryForObject("SELECT auth_version FROM staff WHERE id=?", Long.class, member)).isZero();
        assertThat(sessions.isActive(login.principal(), false)).isTrue();
        LoginSessions.Login rotated = sessions.rotate(login.refreshCookie());
        assertThat(sessions.isActive(rotated.principal(), false)).isTrue();
        String hash = jdbc.queryForObject("SELECT password_hash FROM staff WHERE id=?", String.class, member);
        assertThat(passwords.matches(PASSWORD, hash)).isTrue();
    }

    @Test void deletionRollbackKeepsAssignmentHistoryAndAuthentication() throws Exception {
        long owner = owner();
        long member = member(owner);
        LoginSessions.Login login = sessions.start(member, AccountRole.STAFF);
        LoginSessions.Login manager = sessions.start(owner, AccountRole.OWNER);
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            staffService.delete(manager.principal(), member);
            status.setRollbackOnly();
        });
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff WHERE id=? AND deleted_at IS NULL AND auth_version=0", Long.class, member)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT can_view_dashboard FROM staff_assignment WHERE staff_id=? AND deleted_at IS NULL", Boolean.class, member)).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff_assignment_event e JOIN staff_assignment a ON a.id=e.assignment_id WHERE a.staff_id=?", Long.class, member)).isZero();
        assertThat(sessions.isActive(login.principal(), false)).isTrue();
    }

    @Test void missingLegacyVersionAndDatabaseFailureNeverAuthorizeStaff() throws Exception {
        long member = member(owner());
        LoginSessions.Login login = sessions.start(member, AccountRole.STAFF);
        String token = tokens.issue(login.principal()).accessToken();
        org.mockito.Mockito.doThrow(new org.springframework.dao.DataAccessResourceFailureException("injected DB failure"))
                .when(authentication).current(member, AccountRole.STAFF);
        try {
            mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                    .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
            mvc.perform(post("/api/auth/refresh").header("Origin", authSettings.origin().toString())
                    .cookie(new jakarta.servlet.http.Cookie("stockflow_refresh", login.refreshCookie())))
                    .andExpect(status().isInternalServerError());
        } finally { org.mockito.Mockito.reset(authentication); }
        mvc.perform(post("/api/auth/refresh").header("Origin", authSettings.origin().toString())
                .cookie(new jakarta.servlet.http.Cookie("stockflow_refresh", login.refreshCookie())))
                .andExpect(status().isOk());
        LoginSessions.Login legacy = sessions.start(member, AccountRole.STAFF);
        redis.opsForHash().delete("stockflow:login:" + legacy.principal().sessionId(), "authVersion");
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + tokens.issue(legacy.principal()).accessToken()))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/refresh").header("Origin", authSettings.origin().toString())
                .cookie(new jakarta.servlet.http.Cookie("stockflow_refresh", legacy.refreshCookie())))
                .andExpect(status().isUnauthorized());
    }

    @Test void redisFailureIsClosedAndCommittedResetDoesNotDependOnRedisCleanup() throws Exception {
        long owner = owner();
        long member = member(owner);
        LoginSessions.Login login = sessions.start(member, AccountRole.STAFF);
        LoginSessions.Login manager = sessions.start(owner, AccountRole.OWNER);
        String token = tokens.issue(login.principal()).accessToken();
        org.mockito.Mockito.doThrow(new org.springframework.data.redis.RedisConnectionFailureException("injected Redis failure"))
                .when(redis).execute(org.mockito.ArgumentMatchers.<org.springframework.data.redis.core.script.RedisScript<Long>>any(),
                        org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.any(Object[].class));
        try {
            mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                    .andExpect(status().isInternalServerError());
            mvc.perform(post("/api/auth/refresh").header("Origin", authSettings.origin().toString())
                    .cookie(new jakarta.servlet.http.Cookie("stockflow_refresh", login.refreshCookie())))
                    .andExpect(status().isInternalServerError());
            String loginId = jdbc.queryForObject("SELECT login_id FROM staff WHERE id=?", String.class, member);
            mvc.perform(post("/api/auth/staff/login").contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(java.util.Map.of("loginId", loginId, "password", PASSWORD))))
                    .andExpect(status().isInternalServerError());
            staffService.resetPassword(manager.principal(), member, "reset-during-redis-outage");
        } finally { org.mockito.Mockito.reset(redis); }
        assertThat(jdbc.queryForObject("SELECT auth_version FROM staff WHERE id=?", Long.class, member)).isEqualTo(1);
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/refresh").header("Origin", authSettings.origin().toString())
                .cookie(new jakarta.servlet.http.Cookie("stockflow_refresh", login.refreshCookie())))
                .andExpect(status().isUnauthorized());
    }

    @Test void staffRoleForeignStaffAndInactiveAssignmentDeletionFollowScope() throws Exception {
        long owner = owner();
        long member = member(owner);
        long other = owner();
        String token = ownerToken(other);
        mvc.perform(delete("/api/staff/" + member).header("Authorization", "Bearer " + token)).andExpect(status().isNotFound());
        mvc.perform(put("/api/staff/" + member + "/password").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"newPassword\":\"changed-password\"}"))
                .andExpect(status().isNotFound());
        String staffToken = tokens.issue(sessions.start(member, AccountRole.STAFF).principal()).accessToken();
        mvc.perform(delete("/api/staff/" + member).header("Authorization", "Bearer " + staffToken)).andExpect(status().isForbidden());
        jdbc.update("UPDATE staff_assignment SET deleted_at='2026-01-01 00:00:00',can_view_dashboard=false,can_correct_receipt=false WHERE staff_id=?", member);
        mvc.perform(delete("/api/staff/" + member).header("Authorization", "Bearer " + ownerToken(owner))).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT YEAR(deleted_at) FROM staff_assignment WHERE staff_id=?", Integer.class, member)).isEqualTo(2026);
        assertThat(jdbc.queryForObject("SELECT MONTH(deleted_at) FROM staff_assignment WHERE staff_id=?", Integer.class, member)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff_assignment_event e JOIN staff_assignment a ON a.id=e.assignment_id WHERE a.staff_id=?", Long.class, member)).isZero();
    }

    @Test void simultaneousDuplicateCreationLeavesOnlyOneCompleteAccount() throws Exception {
        long owner = owner();
        long store = store(owner);
        String login = "race-" + UUID.randomUUID();
        String token = ownerToken(owner);
        CountDownLatch gate = new java.util.concurrent.CountDownLatch(1);
        CountDownLatch verified = new java.util.concurrent.CountDownLatch(2);
        org.mockito.Mockito.doAnswer(invocation -> {
            Object hash = invocation.callRealMethod();
            verified.countDown();
            if (!verified.await(20, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException("중복 확인 경합 대기 시간 초과");
            return hash;
        }).when(creationPasswords).encode(PASSWORD);
        // 기존 Hibernate가 생성한 고유 인덱스 이름도 신규 스키마의 이름과 동일하게 처리해야 한다.
        jdbc.execute("ALTER TABLE staff RENAME INDEX uq_staff_login_id TO issue27_legacy_login_id");
        java.util.concurrent.Callable<Integer> attempt = () -> {
            gate.await();
            return create(token, store, login, PASSWORD).andReturn().getResponse().getStatus();
        };
        try (ExecutorService workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            Future<Integer> a = workers.submit(attempt);
            Future<Integer> b = workers.submit(attempt);
            gate.countDown();
            assertThat(java.util.List.of(a.get(20, java.util.concurrent.TimeUnit.SECONDS), b.get(20, java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 409);
        } finally {
            org.mockito.Mockito.reset(creationPasswords);
            jdbc.execute("ALTER TABLE staff RENAME INDEX issue27_legacy_login_id TO uq_staff_login_id");
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff WHERE login_id=?", Long.class, login)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff_assignment WHERE store_id=?", Long.class, store)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM staff_assignment_event e JOIN staff_assignment a ON a.id=e.assignment_id WHERE a.store_id=?", Long.class, store)).isEqualTo(1);
    }

    @Test void requiredPermissionFlagsAndPositiveIdsAreValidated() throws Exception {
        long owner = owner();
        String token = ownerToken(owner);
        mvc.perform(post("/api/staff").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"storeId\":1,\"loginId\":\"missing-flags\",\"displayName\":\"점원\",\"password\":\"valid-password\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(delete("/api/staff/0").header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/staff").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    private org.springframework.test.web.servlet.ResultActions create(String token, long store, String login, String password) throws Exception {
        return mvc.perform(post("/api/staff").header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("storeId", store, "loginId", login, "displayName", "점원", "password", password,
                        "canViewDashboard", true, "canCorrectReceipt", false))));
    }

    private tools.jackson.databind.JsonNode login(String id, String password) throws Exception {
        return json.readTree(loginResult(id, password).getResponse().getContentAsString()).get("data");
    }

    private org.springframework.test.web.servlet.MvcResult loginResult(String id, String password) throws Exception {
        return mvc.perform(post("/api/auth/staff/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("loginId", id, "password", password))))
                .andExpect(status().isOk()).andReturn();
    }

    private void assertRefreshRejected(jakarta.servlet.http.Cookie cookie) throws Exception {
        mvc.perform(post("/api/auth/refresh").header("Origin", authSettings.origin().toString()).cookie(cookie))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(header().doesNotExist("Set-Cookie"));
    }

    private String ownerToken(long id) { return tokens.issue(sessions.start(id, AccountRole.OWNER).principal()).accessToken(); }

    private long member(long owner) {
        long store = store(owner);
        String login = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO staff(owner_id,login_id,password_hash,display_name,created_at,updated_at) VALUES (?,?,?,'점원',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", owner, login, passwords.encode(PASSWORD));
        long member = jdbc.queryForObject("SELECT id FROM staff WHERE login_id=?", Long.class, login);
        jdbc.update("INSERT INTO staff_assignment(staff_id,store_id,can_view_dashboard,can_correct_receipt,created_at,updated_at) VALUES (?,?,true,false,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", member, store);
        return member;
    }

    private long owner() {
        String email = UUID.randomUUID() + "@example.test";
        jdbc.update("INSERT INTO owner(id, email,signup_method,password_hash,display_name,created_at,updated_at) VALUES (?, ?,'EMAIL',?,'점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", OwnerFixture.nextId(jdbc), email, passwords.encode(PASSWORD));
        long owner = jdbc.queryForObject("SELECT id FROM owner WHERE email=?", Long.class, email);
        String order = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO payment(owner_id,provider_code,request_key,merchant_order_id,amount,status,requested_at,approved_at) VALUES (?,'KAKAOPAY',?,?,9900,'APPROVED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", owner, order, order);
        long payment = jdbc.queryForObject("SELECT id FROM payment WHERE merchant_order_id=?", Long.class, order);
        jdbc.update("INSERT INTO entitlement(owner_id,payment_id,acquired_at,starts_at,expires_at) VALUES (?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)-INTERVAL 1 DAY,UTC_TIMESTAMP(6)+INTERVAL 29 DAY)", owner, payment);
        return owner;
    }

    private long store(long owner) {
        jdbc.update("INSERT INTO store(owner_id,name,created_at,updated_at) VALUES (?,'검증 점포',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", owner);
        return jdbc.queryForObject("SELECT id FROM store WHERE owner_id=?", Long.class, owner);
    }
}
