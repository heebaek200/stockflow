package com.stockflow.stockflow.account;


import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.StockflowApplication;
import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow.account.entity.StaffAssignment;
import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.account.service.*;
import java.net.URI;
import java.net.http.*;
import java.util.UUID;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.context.ConfigurableApplicationContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** 업무 API를 대신 만들지 않고 테스트 전용 경로에서 공통 인가와 기존 JWT의 연결을 검증한다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("ci")
@Import(StoreAuthorizationIntegrationTest.Probe.class)
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class StoreAuthorizationIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired StaffService staff;
    @Autowired StoreAuthorization authorization;
    @Autowired StaffEntitlementAccess entitlementAccess;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.stockflow.stockflow.billing.repository.EntitlementRepository entitlements;
    @Autowired jakarta.persistence.EntityManager entities;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactions;
    @LocalServerPort int port;

    @org.junit.jupiter.params.ParameterizedTest(name = "실제 이용권 {0} 상태의 점주·점원 공통 인가")
    @org.junit.jupiter.params.provider.ValueSource(strings = {"유효", "미구매", "만료", "환불", "조회 장애"})
    void currentEntitlementControlsEveryPermissionWithTheExistingJwt(String state) throws Exception {
        assertThat(org.springframework.aop.support.AopUtils.getTargetClass(entitlementAccess))
                .isEqualTo(StaffEntitlementAccessAdapter.class);
        StoreAuthorizationIntegrationTest.Fixture f = fixture();
        String owner = token(f.owner, AccountRole.OWNER), member = token(f.member, AccountRole.STAFF);
        staff.changePermissions(sessions.start(f.owner, AccountRole.OWNER).principal(), f.member,
                new com.stockflow.stockflow.account.dto.StaffRequests.Permissions(true, true));
        for (StoreAuthorization.Permission permission : StoreAuthorization.Permission.values()) {
            probe(member, f.store, permission.name()).andExpect(status().isOk());
        }
        if (state.equals("미구매")) jdbc.update("DELETE FROM entitlement WHERE owner_id=?", f.owner);
        if (state.equals("만료")) jdbc.update("UPDATE entitlement SET expires_at=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND WHERE owner_id=?", f.owner);
        if (state.equals("환불")) {
            String key = UUID.randomUUID().toString();
            jdbc.update("INSERT INTO refund(payment_id,request_key,portone_idempotency_key,amount,status,requested_at,resolved_at) SELECT payment_id,?,?,9900,'SUCCEEDED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6) FROM entitlement WHERE owner_id=?", key, key, f.owner);
        }
        boolean outage = state.equals("조회 장애"), active = state.equals("유효");
        if (outage) org.mockito.Mockito.doThrow(new org.springframework.dao.DataAccessResourceFailureException("이용권 조회 장애 주입"))
                .when(entitlements).existsActiveUnrefundedByOwnerId(org.mockito.ArgumentMatchers.eq(f.owner), org.mockito.ArgumentMatchers.any());
        try {
            mvc.perform(get("/api/stores/" + f.store + "/items").header("Authorization", "Bearer " + member))
                    .andExpect(status().is(active ? 200 : outage ? 500 : 403));
            for (StoreAuthorization.Permission permission : StoreAuthorization.Permission.values()) {
                boolean operation = permission == StoreAuthorization.Permission.STORE_WRITE || permission == StoreAuthorization.Permission.RECEIPT_CORRECTION;
                ResultActions staffRequest = probe(member, f.store, permission.name());
                staffRequest.andExpect(status().is(active ? 200 : outage ? 500 : 403));
                if (!active) staffRequest.andExpect(jsonPath("$.code").value(outage ? "INTERNAL_ERROR" : operation ? "ENTITLEMENT_REQUIRED" : "ACCESS_DENIED"));
                ResultActions ownerRequest = probe(owner, f.store, permission.name());
                ownerRequest.andExpect(status().is(!operation || active ? 200 : outage ? 500 : 403));
                if (operation && !active) ownerRequest.andExpect(jsonPath("$.code").value(outage ? "INTERNAL_ERROR" : "ENTITLEMENT_REQUIRED"));
            }
        } finally { org.mockito.Mockito.reset(entitlements); }
        if (outage) {
            for (StoreAuthorization.Permission permission : StoreAuthorization.Permission.values()) {
                probe(member, f.store, permission.name()).andExpect(status().isOk());
            }
        }
    }

    @Test void permissionsAreIndependentAndEveryRequestUsesCurrentAssignment() throws Exception {
        StoreAuthorizationIntegrationTest.Fixture f = fixture();
        AccountPrincipal manager = sessions.start(f.owner, AccountRole.OWNER).principal();
        LoginSessions.Login login = sessions.start(f.member, AccountRole.STAFF);
        String access = tokens.issue(login.principal()).accessToken();
        mvc.perform(get("/api/stores/" + f.store + "/items").header("Authorization", "Bearer " + access)).andExpect(status().isOk());
        probe(access, f.store, "STORE_READ").andExpect(status().isOk());
        probe(access, f.store, "STORE_WRITE").andExpect(status().isOk());
        probe(access, f.store, "DASHBOARD").andExpect(status().isOk());
        probe(access, f.store, "RECEIPT_CORRECTION").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        staff.changePermissions(manager, f.member, new com.stockflow.stockflow.account.dto.StaffRequests.Permissions(false, true));
        probe(access, f.store, "DASHBOARD").andExpect(status().isForbidden());
        probe(access, f.store, "RECEIPT_CORRECTION").andExpect(status().isOk());
        staff.revokeAssignment(manager, f.member);
        mvc.perform(get("/api/stores/" + f.store + "/items").header("Authorization", "Bearer " + access)).andExpect(status().isNotFound());
        for (String permission : java.util.List.of("STORE_READ", "STORE_WRITE", "DASHBOARD", "RECEIPT_CORRECTION")) {
            probe(access, f.store, permission).andExpect(status().isForbidden());
        }
        staff.restoreAssignment(manager, f.member, new com.stockflow.stockflow.account.dto.StaffRequests.Permissions(true, false));
        mvc.perform(get("/api/stores/" + f.store + "/items").header("Authorization", "Bearer " + access)).andExpect(status().isOk());
        probe(access, f.store, "DASHBOARD").andExpect(status().isOk());
        probe(access, f.store, "RECEIPT_CORRECTION").andExpect(status().isForbidden());
        assertThat(sessions.isActive(login.principal(), false)).isTrue();
    }

    @Test void ownerScopeExpiredStaffAndOwnerReadAndWriteRulesAreDistinct() throws Exception {
        StoreAuthorizationIntegrationTest.Fixture f = fixture(); StoreAuthorizationIntegrationTest.Fixture other = fixture();
        String owner = token(f.owner, AccountRole.OWNER), member = token(f.member, AccountRole.STAFF);
        jdbc.update("INSERT INTO store(owner_id,name,created_at,updated_at) VALUES (?,'동일 점주의 다른 점포',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", f.owner);
        long unassignedStore = jdbc.queryForObject("SELECT MAX(id) FROM store WHERE owner_id=?", Long.class, f.owner);
        probe(owner, unassignedStore, "STORE_READ").andExpect(status().isOk());
        probe(member, unassignedStore, "STORE_READ").andExpect(status().isNotFound());
        probe(owner, other.store, "STORE_READ").andExpect(status().isNotFound());
        probe(member, other.store, "STORE_READ").andExpect(status().isNotFound());
        probe(member, Long.MAX_VALUE, "DASHBOARD").andExpect(status().isNotFound());
        jdbc.update("UPDATE entitlement SET expires_at=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND WHERE owner_id=?", f.owner);
        probe(member, f.store, "STORE_READ").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        probe(member, f.store, "DASHBOARD").andExpect(status().isForbidden());
        probe(owner, f.store, "STORE_READ").andExpect(status().isOk());
        probe(owner, f.store, "DASHBOARD").andExpect(status().isOk());
        probe(owner, f.store, "STORE_WRITE").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        probe(owner, f.store, "RECEIPT_CORRECTION").andExpect(status().isForbidden());
    }

    @Test void authorizationReadsCommittedStateOutsideAnExistingPersistenceContext() {
        StoreAuthorizationIntegrationTest.Fixture f = fixture();
        AccountPrincipal principal = sessions.start(f.member, AccountRole.STAFF).principal();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            StaffAssignment cached = entities.createQuery("SELECT a FROM StaffAssignment a WHERE a.staff.id=:id", StaffAssignment.class)
                    .setParameter("id", f.member).getSingleResult();
            assertThat(cached.getDeletedAt()).isNull();
            TransactionTemplate independent = new TransactionTemplate(transactions);
            independent.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            independent.executeWithoutResult(inner -> jdbc.update("UPDATE staff_assignment SET deleted_at=UTC_TIMESTAMP(6),can_view_dashboard=false WHERE staff_id=?", f.member));
            assertThatThrownBy(() -> authorization.require(principal, f.store, StoreAuthorization.Permission.DASHBOARD))
                    .isInstanceOfSatisfying(BusinessException.class, error -> assertThat(error.code()).isEqualTo(ErrorCode.ACCESS_DENIED));
            assertThat(cached.getDeletedAt()).isNull();
        });
    }

    @Test void twoIndependentHttpContextsObserveRevocationAndRestorationWithTheSameJwt() throws Exception {
        StoreAuthorizationIntegrationTest.Fixture f = fixture();
        String access = token(f.member, AccountRole.STAFF);
        AccountPrincipal manager = sessions.start(f.owner, AccountRole.OWNER).principal();
        try (ConfigurableApplicationContext second = new SpringApplicationBuilder(StockflowApplication.class, Probe.class)
                .run("--spring.profiles.active=ci", "--spring.jpa.hibernate.ddl-auto=validate", "--server.port=0")) {
            int otherPort = ((WebServerApplicationContext) second).getWebServer().getPort();
            assertThat(otherPort).isNotEqualTo(port);
            assertThat(http(otherPort, access, f.store, "DASHBOARD")).isEqualTo(200);
            staff.revokeAssignment(manager, f.member);
            assertThat(http(otherPort, access, f.store, "DASHBOARD")).isEqualTo(403);
            assertThat(http(port, access, f.store, "DASHBOARD")).isEqualTo(403);
            second.getBean(StaffService.class).restoreAssignment(manager, f.member,
                    new com.stockflow.stockflow.account.dto.StaffRequests.Permissions(false, true));
            for (int server : new int[]{port, otherPort}) {
                assertThat(http(server, access, f.store, "RECEIPT_CORRECTION")).isEqualTo(200);
                assertThat(http(server, access, f.store, "DASHBOARD")).isEqualTo(403);
            }
            String managerToken = tokens.issue(manager).accessToken();
            mvc.perform(put("/api/staff/" + f.member + "/permissions").header("Authorization", "Bearer " + managerToken)
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                    .content("{\"canViewDashboard\":true,\"canCorrectReceipt\":false}"))
                    .andExpect(status().isOk());
            for (int server : new int[]{port, otherPort}) {
                assertThat(http(server, access, f.store, "DASHBOARD")).isEqualTo(200);
                assertThat(http(server, access, f.store, "RECEIPT_CORRECTION")).isEqualTo(403);
            }
        }
    }

    private int http(int server, String token, long store, String permission) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server + "/api/issue30-test/" + store + "/" + permission))
                .header("Authorization", "Bearer " + token).GET().build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }
    private org.springframework.test.web.servlet.ResultActions probe(String token, long store, String permission) throws Exception {
        return mvc.perform(get("/api/issue30-test/" + store + "/" + permission).header("Authorization", "Bearer " + token));
    }
    private String token(long id, AccountRole role) { return tokens.issue(sessions.start(id, role).principal()).accessToken(); }

    private Fixture fixture() {
        String name = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO owner(id, email,signup_method,password_hash,display_name,created_at,updated_at) VALUES (?, ?,'EMAIL','unused','검증 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", OwnerFixture.nextId(jdbc), name + "@example.test");
        long owner = jdbc.queryForObject("SELECT id FROM owner WHERE email=?", Long.class, name + "@example.test");
        jdbc.update("INSERT INTO store(owner_id,name,created_at,updated_at) VALUES (?,'검증 점포',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", owner);
        long store = jdbc.queryForObject("SELECT id FROM store WHERE owner_id=?", Long.class, owner);
        jdbc.update("INSERT INTO staff(owner_id,login_id,password_hash,display_name,created_at,updated_at) VALUES (?,?,'unused','검증 점원',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", owner, name);
        long member = jdbc.queryForObject("SELECT id FROM staff WHERE login_id=?", Long.class, name);
        jdbc.update("INSERT INTO staff_assignment(staff_id,store_id,can_view_dashboard,can_correct_receipt,created_at,updated_at) VALUES (?,?,true,false,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", member, store);
        jdbc.update("INSERT INTO payment(owner_id,provider_code,request_key,merchant_order_id,amount,status,requested_at,approved_at) VALUES (?,'KAKAOPAY',?,?,9900,'APPROVED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", owner, name, name);
        long payment = jdbc.queryForObject("SELECT id FROM payment WHERE merchant_order_id=?", Long.class, name);
        jdbc.update("INSERT INTO entitlement(owner_id,payment_id,acquired_at,starts_at,expires_at) VALUES (?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)-INTERVAL 1 DAY,UTC_TIMESTAMP(6)+INTERVAL 1 DAY)", owner, payment);
        return new Fixture(owner, store, member);
    }
    private record Fixture(long owner, long store, long member) {}

    /** 테스트 클래스패스에서 명시적으로 등록하며 실제 업무 처리는 수행하지 않는다. */
    @TestConfiguration(proxyBeanMethods = false)
    @RestController
    static class Probe {
        private final StoreAuthorization authorization;
        Probe(StoreAuthorization authorization) { this.authorization = authorization; }
        @GetMapping("/api/issue30-test/{storeId}/{permission}")
        public void check(@AuthenticationPrincipal AccountPrincipal principal, @PathVariable long storeId,
                @PathVariable StoreAuthorization.Permission permission) {
            authorization.require(principal, storeId, permission);
        }
    }
}
