package com.stockflow.stockflow.account;


import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.entity.Staff;
import com.stockflow.stockflow.StockflowApplication;
import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow.account.security.*;
import java.util.concurrent.Future;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.CountDownLatch;
import java.net.URI;
import java.net.http.*;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

/** 별도 포트·컨텍스트·연결 풀의 두 서버가 동일 DB·Redis 인증 상태를 사용하는지 검증한다. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class StaffMultiServerIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    PasswordEncoder loginPasswords;
    @Autowired com.stockflow.stockflow.account.service.AccountService accounts;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired AuthSettings authSettings;
    @Autowired jakarta.persistence.EntityManager entities;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactions;
    @Autowired AccountAuthentication authentication;
    @LocalServerPort int firstPort;
    ConfigurableApplicationContext second;
    int secondPort;

    @BeforeAll void startSecondServer() {
        second = new SpringApplicationBuilder(StockflowApplication.class).run(
                "--spring.profiles.active=ci", "--spring.jpa.hibernate.ddl-auto=validate", "--server.port=0");
        secondPort = ((WebServerApplicationContext) second).getWebServer().getPort();
        assertThat(secondPort).isNotEqualTo(firstPort);
    }

    @AfterAll void stopSecondServer() { if (second != null) second.close(); }

    @Test void authenticationReadsCommittedVersionOutsideTheCallersPersistenceContext() {
        long member = fixture();
        LoginSessions.Login login = sessions.start(member, AccountRole.STAFF);
        LoginSessions.Login changer = second.getBean(LoginSessions.class).start(member, AccountRole.STAFF);
        new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(status -> {
            Staff cached = entities.find(com.stockflow.stockflow.account.entity.Staff.class, member);
            assertThat(cached.getAuthVersion()).isZero();
            second.getBean(com.stockflow.stockflow.account.service.StaffService.class)
                    .changePassword(changer.principal(), "valid-password-123", "changed-password");
            assertThat(cached.getAuthVersion()).isZero();
            assertThat(authentication.current(member, AccountRole.STAFF).version()).isEqualTo(1L);
            assertThat(sessions.isActive(login.principal(), false)).isFalse();
        });
    }

    @Test void committedPasswordChangeInvalidatesAccessAndRefreshOnBothServers() throws Exception {
        long member = fixture();
        LoginSessions.Login login = sessions.start(member, AccountRole.STAFF);
        String token = tokens.issue(login.principal()).accessToken();
        assertThat(me(firstPort, token)).isEqualTo(200);
        assertThat(me(secondPort, token)).isEqualTo(200);
        LoginSessions.Login other = second.getBean(LoginSessions.class).start(member, AccountRole.STAFF);
        second.getBean(com.stockflow.stockflow.account.service.StaffService.class)
                .changePassword(other.principal(), "valid-password-123", "changed-password");
        assertThat(me(firstPort, token)).isEqualTo(401);
        assertThat(me(secondPort, token)).isEqualTo(401);
        for (int port : new int[]{firstPort, secondPort}) {
            assertThat(refresh(port, login.refreshCookie())).isEqualTo(401);
            assertThat(refresh(port, other.refreshCookie())).isEqualTo(401);
        }
    }

    @Test void delayedOldCredentialLoginNeverAcquiresTheNewVersion() throws Exception {
        long member = fixture();
        var verified = authentication.current(member, AccountRole.STAFF);
        LoginSessions.Login other = second.getBean(LoginSessions.class).start(member, AccountRole.STAFF);
        second.getBean(com.stockflow.stockflow.account.service.StaffService.class)
                .changePassword(other.principal(), "valid-password-123", "changed-password");
        LoginSessions.Login delayed = sessions.start(member, AccountRole.STAFF, verified.uuid(), verified.version());
        String token = tokens.issue(delayed.principal()).accessToken();
        assertThat(me(firstPort, token)).isEqualTo(401);
        assertThat(me(secondPort, token)).isEqualTo(401);
        assertThat(refresh(secondPort, delayed.refreshCookie())).isEqualTo(401);
    }

    @Test void passwordChangeBetweenCredentialReadAndSessionCreationRejectsDelayedLogin() throws Exception {
        long member = fixture();
        String loginId = jdbc.queryForObject("SELECT login_id FROM staff WHERE id=?", String.class, member);
        String hash = jdbc.queryForObject("SELECT password_hash FROM staff WHERE id=?", String.class, member);
        LoginSessions.Login changer = second.getBean(LoginSessions.class).start(member, AccountRole.STAFF);
        CountDownLatch read = new java.util.concurrent.CountDownLatch(1);
        CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        org.mockito.Mockito.doAnswer(invocation -> {
            boolean valid = (boolean) invocation.callRealMethod();
            read.countDown();
            if (!release.await(20, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException("로그인 재개 대기 시간 초과");
            return valid;
        }).when(loginPasswords).matches("valid-password-123", hash);
        try (ExecutorService worker = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            Future<LoginSessions.Login> login = worker.submit(() -> accounts.loginStaff(loginId, "valid-password-123"));
            try {
                assertThat(read.await(20, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                second.getBean(com.stockflow.stockflow.account.service.StaffService.class)
                        .changePassword(changer.principal(), "valid-password-123", "changed-password");
            } finally { release.countDown(); }
            LoginSessions.Login delayed = login.get(20, java.util.concurrent.TimeUnit.SECONDS);
            String token = tokens.issue(delayed.principal()).accessToken();
            assertThat(me(firstPort, token)).isEqualTo(401);
            assertThat(me(secondPort, token)).isEqualTo(401);
            assertThat(refresh(secondPort, delayed.refreshCookie())).isEqualTo(401);
        } finally { org.mockito.Mockito.reset(loginPasswords); }
    }

    @Test void ownerWithoutEntitlementNeverAllowsManagement() {
        long member = fixture();
        long owner = jdbc.queryForObject("SELECT owner_id FROM staff WHERE id=?", Long.class, member);
        AccountPrincipal principal = sessions.start(owner, AccountRole.OWNER).principal();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.resetPassword(principal, member, "changed-password"))
                .isInstanceOfSatisfying(com.stockflow.stockflow._core.error.BusinessException.class,
                        error -> assertThat(error.code()).isEqualTo(com.stockflow.stockflow._core.error.ErrorCode.ENTITLEMENT_REQUIRED));
        assertThat(jdbc.queryForObject("SELECT auth_version FROM staff WHERE id=?", Long.class, member)).isZero();
    }

    @Test void concurrentRefreshAndPasswordChangeCannotLeaveAValidOldLogin() throws Exception {
        try (ExecutorService workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            for (int iteration = 0; iteration < 10; iteration++) {
                long member = fixture();
                LoginSessions.Login login = sessions.start(member, AccountRole.STAFF);
                LoginSessions.Login changer = second.getBean(LoginSessions.class).start(member, AccountRole.STAFF);
                CountDownLatch gate = new java.util.concurrent.CountDownLatch(1);
                Future<LoginSessions.Login> refreshed = workers.submit(() -> {
                    gate.await();
                    try { return sessions.rotate(login.refreshCookie()); }
                    catch (com.stockflow.stockflow._core.error.BusinessException error) {
                        assertThat(error.code()).isEqualTo(com.stockflow.stockflow._core.error.ErrorCode.UNAUTHENTICATED);
                        return null;
                    }
                });
                Future<Boolean> changed = workers.submit(() -> {
                    gate.await();
                    second.getBean(com.stockflow.stockflow.account.service.StaffService.class)
                            .changePassword(changer.principal(), "valid-password-123", "changed-password");
                    return true;
                });
                gate.countDown();
                assertThat(changed.get(20, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                LoginSessions.Login result = refreshed.get(20, java.util.concurrent.TimeUnit.SECONDS);
                if (result != null) {
                    String token = tokens.issue(result.principal()).accessToken();
                    assertThat(me(firstPort, token)).isEqualTo(401);
                    assertThat(me(secondPort, token)).isEqualTo(401);
                    assertThat(refresh(secondPort, result.refreshCookie())).isEqualTo(401);
                }
                assertThat(me(secondPort, tokens.issue(login.principal()).accessToken())).isEqualTo(401);
            }
        }
    }

    @Test void simultaneousPasswordChangesHaveOneWinnerAndOneVersionIncrement() throws Exception {
        long member = fixture();
        LoginSessions.Login first = sessions.start(member, AccountRole.STAFF);
        LoginSessions otherSessions = second.getBean(LoginSessions.class);
        LoginSessions.Login other = otherSessions.start(member, AccountRole.STAFF);
        CountDownLatch gate = new java.util.concurrent.CountDownLatch(1);
        try (ExecutorService workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Boolean> changeFirst = () -> change(gate,
                    second.getBean(com.stockflow.stockflow.account.service.StaffService.class), other.principal());
            Future<Boolean> a = workers.submit(() -> change(gate, firstService(), first.principal()));
            Future<Boolean> b = workers.submit(changeFirst);
            gate.countDown();
            assertThat(java.util.List.of(a.get(20, java.util.concurrent.TimeUnit.SECONDS), b.get(20, java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
            assertThat(jdbc.queryForObject("SELECT auth_version FROM staff WHERE id=?", Long.class, member)).isEqualTo(1);
        }
    }

    @Autowired com.stockflow.stockflow.account.service.StaffService service;
    private com.stockflow.stockflow.account.service.StaffService firstService() { return service; }

    private boolean change(java.util.concurrent.CountDownLatch gate,
            com.stockflow.stockflow.account.service.StaffService target, AccountPrincipal principal) throws Exception {
        gate.await();
        try { target.changePassword(principal, "valid-password-123", "changed-password"); return true; }
        catch (com.stockflow.stockflow._core.error.BusinessException error) {
            assertThat(error.code()).isEqualTo(com.stockflow.stockflow._core.error.ErrorCode.UNAUTHENTICATED);
            return false;
        }
    }

    long fixture() {
        String name = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO owner(id, email,signup_method,password_hash,display_name,created_at,updated_at) VALUES (?, ?,'EMAIL',?,'검증 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", OwnerFixture.nextId(jdbc), name + "@example.test", passwords.encode("valid-password-123"));
        long owner = jdbc.queryForObject("SELECT id FROM owner WHERE email=?", Long.class, name + "@example.test");
        jdbc.update("INSERT INTO store(owner_id,name,created_at,updated_at) VALUES (?,'검증 점포',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", owner);
        long store = jdbc.queryForObject("SELECT id FROM store WHERE owner_id=?", Long.class, owner);
        jdbc.update("INSERT INTO staff(owner_id,login_id,password_hash,display_name,created_at,updated_at) VALUES (?,?,?,'검증 점원',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", owner, name, passwords.encode("valid-password-123"));
        long member = jdbc.queryForObject("SELECT id FROM staff WHERE login_id=?", Long.class, name);
        jdbc.update("INSERT INTO staff_assignment(staff_id,store_id,can_view_dashboard,can_correct_receipt,created_at,updated_at) VALUES (?,?,true,false,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", member, store);
        return member;
    }

    int me(int port, String token) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/auth/me"))
                .header("Authorization", "Bearer " + token).GET().build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    int refresh(int port, String cookie) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/auth/refresh"))
                .header("Origin", authSettings.origin().toString()).header("Cookie", "stockflow_refresh=" + cookie)
                .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
