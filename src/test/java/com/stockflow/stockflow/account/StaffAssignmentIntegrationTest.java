package com.stockflow.stockflow.account;


import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow.account.security.*;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.CountDownLatch;
import java.util.Map;
import java.util.List;
import java.sql.Timestamp;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** 실제 DB·Redis와 기존 JWT를 통해 배정 관리 계약과 변경 경합을 검증한다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class StaffAssignmentIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired AuthSettings settings;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.stockflow.stockflow.account.repository.StaffAssignmentEventRepository events;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.stockflow.stockflow.billing.repository.EntitlementRepository entitlements;

    @org.junit.jupiter.params.ParameterizedTest(name = "이용권 {0} 상태의 배정 변경 거절과 이력 보존")
    @org.junit.jupiter.params.provider.ValueSource(strings = {"미구매", "만료", "환불", "조회 장애"})
    void unavailableEntitlementPreservesActiveAndRevokedAssignments(String state) throws Exception {
        long owner = owner(), store = store(owner), active = member(owner, store), revoked = member(owner, store);
        String manager = ownerToken(owner);
        revoke(manager, revoked).andExpect(status().isNoContent());
        List<Map<String,Object>> before = jdbc.queryForList("SELECT * FROM staff_assignment WHERE staff_id IN (?,?) ORDER BY id", active, revoked);
        List<Map<String,Object>> history = jdbc.queryForList("SELECT e.* FROM staff_assignment_event e JOIN staff_assignment a ON a.id=e.assignment_id WHERE a.staff_id IN (?,?) ORDER BY e.id", active, revoked);
        if (state.equals("미구매")) jdbc.update("DELETE FROM entitlement WHERE owner_id=?", owner);
        if (state.equals("만료")) jdbc.update("UPDATE entitlement SET expires_at=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND WHERE owner_id=?", owner);
        if (state.equals("환불")) {
            String key = UUID.randomUUID().toString();
            jdbc.update("INSERT INTO refund(payment_id,request_key,portone_idempotency_key,amount,status,requested_at,resolved_at) SELECT payment_id,?,?,9900,'SUCCEEDED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6) FROM entitlement WHERE owner_id=?", key, key, owner);
        }
        boolean outage = state.equals("조회 장애");
        if (outage) org.mockito.Mockito.doThrow(new org.springframework.dao.DataAccessResourceFailureException("이용권 조회 장애 주입"))
                .when(entitlements).existsActiveUnrefundedByOwnerId(org.mockito.ArgumentMatchers.eq(owner), org.mockito.ArgumentMatchers.any());
        try {
            int expected = outage ? 500 : 403;
            String code = outage ? "INTERNAL_ERROR" : "ENTITLEMENT_REQUIRED";
            permissions(manager, active, false, true).andExpect(status().is(expected)).andExpect(jsonPath("$.code").value(code));
            revoke(manager, active).andExpect(status().is(expected)).andExpect(jsonPath("$.code").value(code));
            restore(manager, revoked, false, true).andExpect(status().is(expected)).andExpect(jsonPath("$.code").value(code));
            mvc.perform(get("/api/staff").param("storeId", "" + store).header("Authorization", bearer(manager)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(2));
        } finally { org.mockito.Mockito.reset(entitlements); }
        assertThat(jdbc.queryForList("SELECT * FROM staff_assignment WHERE staff_id IN (?,?) ORDER BY id", active, revoked)).isEqualTo(before);
        assertThat(jdbc.queryForList("SELECT e.* FROM staff_assignment_event e JOIN staff_assignment a ON a.id=e.assignment_id WHERE a.staff_id IN (?,?) ORDER BY e.id", active, revoked)).isEqualTo(history);
        if (outage) restore(manager, revoked, false, true).andExpect(status().isOk());
    }

    @Test void listFiltersOwnedStoresIncludesRevokedAndExcludesDeletedAccounts() throws Exception {
        long owner = owner(), firstStore = store(owner), secondStore = store(owner);
        long first = member(owner, firstStore), revoked = member(owner, firstStore);
        long second = member(owner, secondStore), deleted = member(owner, firstStore);
        long foreignOwner = owner(), foreignStore = store(foreignOwner);
        member(foreignOwner, foreignStore);
        jdbc.update("UPDATE staff SET deleted_at=UTC_TIMESTAMP(6) WHERE id=?", deleted);
        jdbc.update("UPDATE staff_assignment SET deleted_at=UTC_TIMESTAMP(6),can_view_dashboard=false WHERE staff_id=?", revoked);
        jdbc.update("UPDATE entitlement SET expires_at=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND WHERE owner_id=?", owner);
        String token = ownerToken(owner);
        mvc.perform(get("/api/staff").header("Authorization", bearer(token)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.items[0].id").value(second))
                .andExpect(jsonPath("$.data.items[1].id").value(revoked))
                .andExpect(jsonPath("$.data.items[1].assignmentActive").value(false))
                .andExpect(jsonPath("$.data.items[1].canViewDashboard").value(false))
                .andExpect(jsonPath("$.data.items[1].canCorrectReceipt").value(false));
        mvc.perform(get("/api/staff").param("storeId", "" + firstStore).param("size", "1").param("page", "1")
                .header("Authorization", bearer(token)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.items[0].id").value(first));
        mvc.perform(get("/api/staff").param("page", "21474836").header("Authorization", bearer(token)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isEmpty())
                .andExpect(jsonPath("$.data.totalElements").value(3));
        mvc.perform(get("/api/staff").param("storeId", "" + foreignStore).header("Authorization", bearer(token)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test void revokeRetryRestoreAndPermissionNoOpPreserveHistoryAndAuthentication() throws Exception {
        long owner = owner(), store = store(owner), member = member(owner, store);
        String manager = ownerToken(owner);
        LoginSessions.Login login = sessions.start(member, AccountRole.STAFF);
        String access = tokens.issue(login.principal()).accessToken();
        permissions(manager, member, true, false).andExpect(status().isOk());
        assertThat(eventCount(member)).isZero();
        revoke(manager, member).andExpect(status().isNoContent()).andExpect(content().string(""));
        Timestamp revokedAt = jdbc.queryForObject("SELECT deleted_at FROM staff_assignment WHERE staff_id=?", java.sql.Timestamp.class, member);
        revoke(manager, member).andExpect(status().isNoContent());
        assertThat(eventCount(member)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT deleted_at FROM staff_assignment WHERE staff_id=?", java.sql.Timestamp.class, member)).isEqualTo(revokedAt);
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(access))).andExpect(status().isForbidden());
        permissions(manager, member, false, true).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
        restore(manager, member, false, true).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.storeId").value(store))
                .andExpect(jsonPath("$.data.assignmentActive").value(true))
                .andExpect(jsonPath("$.data.canViewDashboard").value(false))
                .andExpect(jsonPath("$.data.canCorrectReceipt").value(true));
        restore(manager, member, true, true).andExpect(status().isConflict());
        permissions(manager, member, true, false).andExpect(status().isOk());
        permissions(manager, member, true, false).andExpect(status().isOk());
        assertThat(eventCount(member)).isEqualTo(3);
        List<Map<String,Object>> history = jdbc.queryForList("SELECT e.* FROM staff_assignment_event e JOIN staff_assignment a ON a.id=e.assignment_id WHERE a.staff_id=? ORDER BY e.id", member);
        assertThat(history).allSatisfy(row -> {
            assertThat(row.get("actor_type")).isEqualTo("OWNER");
            assertThat(((Number) row.get("actor_owner_id")).longValue()).isEqualTo(owner);
            assertThat(row.get("actor_staff_id")).isNull();
        });
        JsonNode before = json.readTree(history.get(0).get("previous_permissions").toString());
        JsonNode after = json.readTree(history.get(0).get("current_permissions").toString());
        assertThat(before.get("assignmentActive").asBoolean()).isTrue();
        assertThat(after.get("assignmentActive").asBoolean()).isFalse();
        assertThat(after.get("canViewDashboard").asBoolean()).isFalse();
        assertThat(after.get("canCorrectReceipt").asBoolean()).isFalse();
        assertThat(jdbc.queryForObject("SELECT auth_version FROM staff WHERE id=?", Long.class, member)).isZero();
        assertThat(sessions.isActive(login.principal(), false)).isTrue();
        mvc.perform(get("/api/auth/me").header("Authorization", bearer(access))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.staffContext.canViewDashboard").value(true))
                .andExpect(jsonPath("$.data.staffContext.canCorrectReceipt").value(false));
        mvc.perform(post("/api/auth/refresh").header("Origin", settings.origin().toString())
                .cookie(new jakarta.servlet.http.Cookie("stockflow_refresh", login.refreshCookie())))
                .andExpect(status().isOk());
    }

    @Test void rolesOwnershipDeletedAccountsAndEntitlementAreEnforced() throws Exception {
        long owner = owner(), store = store(owner), member = member(owner, store);
        String manager = ownerToken(owner), foreign = ownerToken(owner());
        String staff = tokens.issue(sessions.start(member, AccountRole.STAFF).principal()).accessToken();
        for (String path : List.of("permissions", "assignment")) {
            change(foreign, member, path, true, true).andExpect(status().isNotFound());
            change(staff, member, path, true, true).andExpect(status().isForbidden());
        }
        revoke(foreign, member).andExpect(status().isNotFound());
        revoke(staff, member).andExpect(status().isForbidden());
        mvc.perform(get("/api/staff").header("Authorization", bearer(staff))).andExpect(status().isForbidden());
        jdbc.update("UPDATE entitlement SET expires_at=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND WHERE owner_id=?", owner);
        permissions(manager, member, false, true).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        revoke(manager, member).andExpect(status().isForbidden());
        restore(manager, member, false, true).andExpect(status().isForbidden());
        assertThat(eventCount(member)).isZero();
        jdbc.update("UPDATE entitlement SET expires_at=UTC_TIMESTAMP(6)+INTERVAL 1 DAY WHERE owner_id=?", owner);
        mvc.perform(delete("/api/staff/" + member).header("Authorization", bearer(manager))).andExpect(status().isNoContent());
        revoke(manager, member).andExpect(status().isNotFound());
        restore(manager, member, false, true).andExpect(status().isNotFound());
        permissions(manager, member, false, true).andExpect(status().isNotFound());
    }

    @Test void paginationIdentifiersAndRequiredFlagsFollowTheCurrentContract() throws Exception {
        long owner = owner(), member = member(owner, store(owner));
        String token = ownerToken(owner);
        for (String page : List.of("-1", "21474837", "2147483648")) {
            mvc.perform(get("/api/staff").param("page", page).header("Authorization", bearer(token)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("page"));
        }
        for (String size : List.of("0", "101")) {
            mvc.perform(get("/api/staff").param("size", size).header("Authorization", bearer(token)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("size"));
        }
        mvc.perform(get("/api/staff").param("page", "wrong").header("Authorization", bearer(token)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(get("/api/staff").param("storeId", "0").header("Authorization", bearer(token))).andExpect(status().isBadRequest());
        for (String path : List.of("permissions", "assignment")) {
            mvc.perform(put("/api/staff/" + member + "/" + path).header("Authorization", bearer(token))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"canViewDashboard\":true}"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
            change(token, 0, path, true, true).andExpect(status().isBadRequest());
        }
        revoke(token, 0).andExpect(status().isBadRequest());
        mvc.perform(get("/api/staff")).andExpect(status().isUnauthorized());
    }

    @Test void concurrentRevokesAndRestoresHaveOnlyOneTransition() throws Exception {
        long owner = owner(), member = member(owner, store(owner));
        String token = ownerToken(owner);
        assertThat(race(() -> revoke(token, member).andReturn().getResponse().getStatus()))
                .containsExactlyInAnyOrder(204, 204);
        assertThat(eventCount(member)).isEqualTo(1);
        assertThat(race(() -> restore(token, member, false, true).andReturn().getResponse().getStatus()))
                .containsExactlyInAnyOrder(200, 409);
        assertThat(eventCount(member)).isEqualTo(2);
        assertThat(race(() -> permissions(token, member, true, false).andReturn().getResponse().getStatus()))
                .containsExactlyInAnyOrder(200, 200);
        assertThat(eventCount(member)).isEqualTo(3);
    }

    @Test void historyFailureRollsBackEachAssignmentMutation() throws Exception {
        long owner = owner(), member = member(owner, store(owner));
        String token = ownerToken(owner);
        try {
            failHistory();
            permissions(token, member, false, true).andExpect(status().isInternalServerError());
            revoke(token, member).andExpect(status().isInternalServerError());
            assertThat(eventCount(member)).isZero();
            assertThat(jdbc.queryForObject("SELECT deleted_at FROM staff_assignment WHERE staff_id=?", java.sql.Timestamp.class, member)).isNull();
            assertThat(jdbc.queryForObject("SELECT can_view_dashboard FROM staff_assignment WHERE staff_id=?", Boolean.class, member)).isTrue();
            org.mockito.Mockito.reset(events);
            revoke(token, member).andExpect(status().isNoContent());
            failHistory();
            restore(token, member, false, true).andExpect(status().isInternalServerError());
            assertThat(eventCount(member)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT deleted_at FROM staff_assignment WHERE staff_id=?", java.sql.Timestamp.class, member)).isNotNull();
            assertThat(jdbc.queryForObject("SELECT can_correct_receipt FROM staff_assignment WHERE staff_id=?", Boolean.class, member)).isFalse();
        } finally { org.mockito.Mockito.reset(events); }
    }

    @Test void concurrentPermissionChangeAndRevokeKeepAContinuousHistory() throws Exception {
        long owner = owner(), member = member(owner, store(owner));
        String token = ownerToken(owner);
        List<Integer> result = race(() -> permissions(token, member, false, true).andReturn().getResponse().getStatus(),
                () -> revoke(token, member).andReturn().getResponse().getStatus());
        assertThat(result.get(0)).isIn(200, 409);
        assertThat(result.get(1)).isEqualTo(204);
        assertThat(eventCount(member)).isEqualTo(result.get(0) == 200 ? 2 : 1);
        assertHistoryEndsAtRevoked(member);
    }

    @Test void concurrentRestoreAndAccountDeletionCannotLeaveAnActiveAssignment() throws Exception {
        long owner = owner(), member = member(owner, store(owner));
        String token = ownerToken(owner);
        revoke(token, member).andExpect(status().isNoContent());
        List<Integer> result = race(() -> restore(token, member, true, true).andReturn().getResponse().getStatus(),
                () -> mvc.perform(delete("/api/staff/" + member).header("Authorization", bearer(token))).andReturn().getResponse().getStatus());
        assertThat(result.get(0)).isIn(200, 404);
        assertThat(result.get(1)).isEqualTo(204);
        assertThat(eventCount(member)).isEqualTo(result.get(0) == 200 ? 3 : 1);
        assertHistoryEndsAtRevoked(member);
        assertThat(jdbc.queryForObject("SELECT auth_version FROM staff WHERE id=?", Long.class, member)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT deleted_at FROM staff WHERE id=?", java.sql.Timestamp.class, member)).isNotNull();
    }

    private void failHistory() {
        org.mockito.Mockito.doThrow(new org.springframework.dao.DataIntegrityViolationException("검증용 이력 저장 실패"))
                .when(events).save(org.mockito.ArgumentMatchers.any(com.stockflow.stockflow.account.entity.StaffAssignmentEvent.class));
    }

    private void assertHistoryEndsAtRevoked(long member) {
        List<Map<String,Object>> history = jdbc.queryForList("SELECT e.previous_permissions,e.current_permissions FROM staff_assignment_event e JOIN staff_assignment a ON a.id=e.assignment_id WHERE a.staff_id=? ORDER BY e.id", member);
        for (int index = 1; index < history.size(); index++) {
            assertThat(json.readTree(history.get(index).get("previous_permissions").toString()))
                    .isEqualTo(json.readTree(history.get(index - 1).get("current_permissions").toString()));
        }
        JsonNode last = json.readTree(history.getLast().get("current_permissions").toString());
        assertThat(last.get("assignmentActive").asBoolean()).isFalse();
        assertThat(last.get("canViewDashboard").asBoolean()).isFalse();
        assertThat(last.get("canCorrectReceipt").asBoolean()).isFalse();
        assertThat(jdbc.queryForObject("SELECT deleted_at FROM staff_assignment WHERE staff_id=?", java.sql.Timestamp.class, member)).isNotNull();
    }

    private List<Integer> race(Callable<Integer> action) throws Exception {
        return race(action, action);
    }

    private List<Integer> race(Callable<Integer> firstAction, Callable<Integer> secondAction) throws Exception {
        CountDownLatch gate = new CountDownLatch(1);
        try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
            Future<Integer> first = workers.submit(() -> { gate.await(); return firstAction.call(); });
            Future<Integer> second = workers.submit(() -> { gate.await(); return secondAction.call(); });
            gate.countDown();
            return List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
        }
    }

    private ResultActions permissions(String token, long member, boolean dashboard, boolean receipt) throws Exception { return change(token, member, "permissions", dashboard, receipt); }
    private ResultActions restore(String token, long member, boolean dashboard, boolean receipt) throws Exception { return change(token, member, "assignment", dashboard, receipt); }
    private ResultActions change(String token, long member, String path, boolean dashboard, boolean receipt) throws Exception {
        return mvc.perform(put("/api/staff/" + member + "/" + path).header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("canViewDashboard", dashboard, "canCorrectReceipt", receipt))));
    }
    private ResultActions revoke(String token, long member) throws Exception { return mvc.perform(delete("/api/staff/" + member + "/assignment").header("Authorization", bearer(token))); }
    private long eventCount(long member) { return jdbc.queryForObject("SELECT COUNT(*) FROM staff_assignment_event e JOIN staff_assignment a ON a.id=e.assignment_id WHERE a.staff_id=?", Long.class, member); }
    private String ownerToken(long owner) { return tokens.issue(sessions.start(owner, AccountRole.OWNER).principal()).accessToken(); }
    private String bearer(String token) { return "Bearer " + token; }

    private long owner() {
        String email = UUID.randomUUID() + "@example.test", order = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO owner(id, email,signup_method,password_hash,display_name,created_at,updated_at) VALUES (?, ?,'EMAIL','unused-test-password','배정 검증 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", OwnerFixture.nextId(jdbc), email);
        long owner = jdbc.queryForObject("SELECT id FROM owner WHERE email=?", Long.class, email);
        jdbc.update("INSERT INTO payment(owner_id,provider_code,request_key,merchant_order_id,amount,status,requested_at,approved_at) VALUES (?,'KAKAOPAY',?,?,9900,'APPROVED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", owner, order, order);
        long payment = jdbc.queryForObject("SELECT id FROM payment WHERE merchant_order_id=?", Long.class, order);
        jdbc.update("INSERT INTO entitlement(owner_id,payment_id,acquired_at,starts_at,expires_at) VALUES (?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)-INTERVAL 1 DAY,UTC_TIMESTAMP(6)+INTERVAL 1 DAY)", owner, payment);
        return owner;
    }
    private long store(long owner) {
        String name = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO store(owner_id,name,created_at,updated_at) VALUES (?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", owner, name);
        return jdbc.queryForObject("SELECT id FROM store WHERE owner_id=? AND name=?", Long.class, owner, name);
    }
    private long member(long owner, long store) {
        String login = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO staff(owner_id,login_id,password_hash,display_name,created_at,updated_at) VALUES (?,?,'unused-test-password','배정 검증 점원',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", owner, login);
        long member = jdbc.queryForObject("SELECT id FROM staff WHERE login_id=?", Long.class, login);
        jdbc.update("INSERT INTO staff_assignment(staff_id,store_id,can_view_dashboard,can_correct_receipt,created_at,updated_at) VALUES (?,?,true,false,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", member, store);
        return member;
    }
}
