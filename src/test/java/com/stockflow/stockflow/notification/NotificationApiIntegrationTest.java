package com.stockflow.stockflow.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockflow.stockflow.account.security.AccessTokens;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.notification.enums.NotificationType;
import com.stockflow.stockflow.notification.repository.EmailDeliveryRepository;
import com.stockflow.stockflow.notification.repository.NotificationRepository;
import com.stockflow.stockflow.notification.service.NotificationCreationService;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = "stockflow.auth.mail-from=stockflow-test@example.test")
@AutoConfigureMockMvc
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class NotificationApiIntegrationTest {
    private static final String PATH = "/api/notifications";
    private static final LocalDateTime NOTIFIED_AT = LocalDateTime.of(2026, 12, 6, 8, 0);
    private static final LocalDateTime ALREADY_READ_AT = NOTIFIED_AT.plusHours(1);

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired NotificationRepository notifications;
    @Autowired EmailDeliveryRepository emailDeliveries;
    @Autowired NotificationCreationService notificationCreation;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired EntityManager entityManager;
    @MockitoBean JavaMailSender mailSender;

    private final List<Long> owners = new ArrayList<>();
    private final List<LoginSessions.Login> logins = new ArrayList<>();

    @Test
    void createsTestExpiryAlertsOnceForTheSignedInOwnerWithoutEmailDelivery() throws Exception {
        long ownerId = createOwner();
        String authorization = authorization(startLogin(ownerId, AccountRole.OWNER));
        String testPath = PATH + "/test/entitlement-expiry";

        mvc.perform(post(testPath)).andExpect(status().isUnauthorized());
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post(testPath).header(HttpHeaders.AUTHORIZATION, authorization))
                    .andExpect(status().isNoContent());
        }
        mvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.unreadCount").value(3));

        assertThat(jdbc.queryForList("SELECT event_key FROM notification WHERE owner_id = ?", String.class, ownerId))
                .containsExactlyInAnyOrder("test:entitlement:expiry:days:7", "test:entitlement:expiry:days:3",
                        "test:entitlement:expiry:days:1");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM email_delivery e JOIN notification n ON n.id = e.notification_id
                WHERE n.owner_id = ?
                """, Long.class, ownerId)).isZero();
    }

    /** 헤더 목록의 페이지 처리와 전체 읽음의 대상 범위를 실제 DB에서 확인한다. */
    @Test
    void listsOnlyOwnedHeaderAlertsAndMarksAllUnreadHeaderAlertsAcrossPages() throws Exception {
        long ownerId = createOwner();
        long otherOwnerId = createOwner();
        long storeId = createStore(ownerId, "첫 번째 점포");
        long otherStoreId = createStore(ownerId, "두 번째 점포");
        long shortage = createAlert(ownerId, storeId, NotificationType.STOCK_SHORTAGE, true, null);
        long excess = createAlert(ownerId, otherStoreId, NotificationType.STOCK_EXCESS, true, null);
        long expiry = createAlert(ownerId, null, NotificationType.ENTITLEMENT_EXPIRY, true, null);
        long alreadyRead = createAlert(ownerId, storeId, NotificationType.STOCK_EXCESS, true, ALREADY_READ_AT);
        long hidden = createAlert(ownerId, storeId, NotificationType.STOCK_SHORTAGE, false, null);
        long foreign = createAlert(otherOwnerId, null, NotificationType.ENTITLEMENT_EXPIRY, true, null);
        jdbc.update("UPDATE notification SET notified_at = ? WHERE id = ?", NOTIFIED_AT.plusMinutes(1), shortage);
        String authorization = authorization(startLogin(ownerId, AccountRole.OWNER));

        // ID가 작은 최신 알림이 먼저 나오고, 같은 시각의 알림은 ID 내림차순으로 나온다.
        mvc.perform(get(PATH).param("size", "2").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].id").value(is(shortage), Long.class))
                .andExpect(jsonPath("$.data.items[0].type").value("STOCK_SHORTAGE"))
                .andExpect(jsonPath("$.data.items[1].id").value(is(alreadyRead), Long.class))
                .andExpect(jsonPath("$.data.totalElements").value(4))
                .andExpect(jsonPath("$.data.unreadCount").value(3));
        mvc.perform(get(PATH).param("page", "1").param("size", "2")
                        .header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].id").value(is(expiry), Long.class))
                .andExpect(jsonPath("$.data.items[1].id").value(is(excess), Long.class))
                .andExpect(jsonPath("$.data.unreadCount").value(3));
        mvc.perform(get(PATH).param("page", "21474836")
                        .param("size", "100").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isEmpty())
                .andExpect(jsonPath("$.data.totalElements").value(4))
                .andExpect(jsonPath("$.data.unreadCount").value(3));
        for (String page : List.of("21474837", "2147483648", Long.toString(Long.MAX_VALUE))) {
            mvc.perform(get(PATH).param("page", page).param("size", "1")
                            .header(HttpHeaders.AUTHORIZATION, authorization))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("page"))
                    .andExpect(jsonPath("$.errors[0].code").value("OUT_OF_RANGE"));
        }

        mvc.perform(patch(PATH + "/read-all").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.unreadCount").value(0));
        // 응답 건수만으로 숨김 알림이나 타인 알림의 갱신 여부를 알 수 없어 DB도 확인한다.
        assertThat(readAt(shortage)).isNotNull();
        assertThat(readAt(excess)).isNotNull();
        assertThat(readAt(expiry)).isNotNull();
        assertThat(readAt(hidden)).isNull();
        assertThat(readAt(foreign)).isNull();
        assertThat(readAt(alreadyRead)).isEqualTo(ALREADY_READ_AT);
    }

    /** 반복 요청이 읽음 시각을 바꾸지 않고 소유 범위 밖의 알림을 거부하는지 확인한다. */
    @Test
    void preservesTheFirstReadTimeAndRejectsAlertsOutsideTheHeaderScope() throws Exception {
        long ownerId = createOwner();
        long own = createAlert(ownerId, null, NotificationType.ENTITLEMENT_EXPIRY, true, null);
        long hidden = createAlert(ownerId, null, NotificationType.ENTITLEMENT_EXPIRY, false, null);
        long foreign = createAlert(createOwner(), null, NotificationType.ENTITLEMENT_EXPIRY, true, null);
        String authorization = authorization(startLogin(ownerId, AccountRole.OWNER));

        for (long deniedId : new long[]{hidden, foreign, Long.MAX_VALUE}) {
            mvc.perform(patch(PATH + "/{id}/read", deniedId).header(HttpHeaders.AUTHORIZATION, authorization))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        }
        mvc.perform(patch(PATH + "/{id}/read", own).header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.unreadCount").value(0));
        LocalDateTime firstRead = readAt(own);
        mvc.perform(patch(PATH + "/{id}/read", own).header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.unreadCount").value(0));
        assertThat(firstRead).isNotNull().isEqualTo(readAt(own));
        assertThat(readAt(hidden)).isNull();
        assertThat(readAt(foreign)).isNull();
    }

    /** 자동 조회를 반복해도 Redis 로그인 활동 시각과 TTL이 연장되지 않는지 확인한다. */
    @Test
    void automaticPollingDoesNotExtendTheRedisLogin() throws Exception {
        LoginSessions.Login login = startLogin(createOwner(), AccountRole.OWNER);
        String key = "stockflow:login:" + login.principal().sessionId();
        String authorization = authorization(login);
        // TTL을 미리 줄여 활동으로 잘못 기록되면 3시간으로 돌아가는 것을 검출한다.
        redis.expire(key, Duration.ofSeconds(60));
        long initialTtl = redis.getExpire(key, TimeUnit.MILLISECONDS);
        Object initialActivity = redis.opsForHash().get(key, "activity");
        assertThat(initialActivity).isNotNull();

        for (int request = 0; request < 2; request++) {
            mvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, authorization))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isEmpty())
                    .andExpect(jsonPath("$.data.page").value(0)).andExpect(jsonPath("$.data.size").value(20));
        }
        assertThat(redis.opsForHash().get(key, "activity")).isEqualTo(initialActivity);
        assertThat(redis.getExpire(key, TimeUnit.MILLISECONDS)).isPositive().isLessThanOrEqualTo(initialTtl);
    }

    /** 헤더 알림 세 API의 역할 제한과 목록 입력 오류 계약을 확인한다. */
    @Test
    void rejectsUnauthenticatedAndStaffRequestsAndReturnsTheExpectedInputErrors() throws Exception {
        long ownerId = createOwner();
        String staff = authorization(startLogin(createStaff(ownerId), AccountRole.STAFF));
        String owner = authorization(startLogin(ownerId, AccountRole.OWNER));
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        mvc.perform(patch(PATH + "/1/read")).andExpect(status().isUnauthorized());
        mvc.perform(patch(PATH + "/read-all")).andExpect(status().isUnauthorized());
        mvc.perform(get(PATH).header(HttpHeaders.AUTHORIZATION, staff)).andExpect(status().isForbidden());
        mvc.perform(patch(PATH + "/1/read").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isForbidden());
        mvc.perform(patch(PATH + "/read-all").header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isForbidden());
        mvc.perform(get(PATH).param("page", "abc").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(get(PATH).param("size", "101").header(HttpHeaders.AUTHORIZATION, owner))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    /** DB 고유 제약과 원자 선점으로 두 서버의 동일 이벤트·메일 중복을 막고 실패 상태를 기록한다. */
    @Test
    void deduplicatesConcurrentNotificationAndEmailDeliveryAttempts() throws Exception {
        long ownerId = createOwner();
        LocalDateTime finalExpiresAt = LocalDateTime.of(2026, 12, 21, 9, 0);
        String eventKey = "entitlement:expires:20261221T090000000000:days:7";
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        transaction.executeWithoutResult(status -> {
            entityManager.find(Owner.class, ownerId, LockModeType.PESSIMISTIC_WRITE);
            notificationCreation.createEntitlementExpiryAlert(ownerId, finalExpiresAt, 7, NOTIFIED_AT, true);
        });
        long notificationId = jdbc.queryForObject(
                "SELECT id FROM notification WHERE owner_id = ? AND event_key = ?", Long.class, ownerId, eventKey);
        LocalDateTime initiallyStoredAt = jdbc.queryForObject(
                "SELECT notified_at FROM notification WHERE owner_id = ? AND event_key = ?",
                LocalDateTime.class, ownerId, eventKey);

        transaction.executeWithoutResult(status -> {
            entityManager.find(Owner.class, ownerId, LockModeType.PESSIMISTIC_WRITE);
            notificationCreation.createEntitlementExpiryAlert(
                    ownerId, finalExpiresAt, 7, NOTIFIED_AT.plusDays(1), false);
        });

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE owner_id = ? AND event_key = ?",
                Long.class, ownerId, eventKey)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM email_delivery WHERE notification_id = ?",
                Long.class, notificationId)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT notified_at FROM notification WHERE id = ?",
                LocalDateTime.class, notificationId)).isEqualTo(initiallyStoredAt);
        assertThat(jdbc.queryForObject("SELECT header_visible FROM notification WHERE id = ?",
                Boolean.class, notificationId)).isTrue();
        assertThat(jdbc.queryForMap("SELECT status, attempt_count FROM email_delivery WHERE notification_id = ?",
                notificationId))
                .containsEntry("status", "SENT")
                .containsEntry("attempt_count", 1);
        org.mockito.Mockito.verify(mailSender, org.mockito.Mockito.times(1))
                .send(org.mockito.ArgumentMatchers.any(org.springframework.mail.SimpleMailMessage.class));

        // 테스트의 원자 선점 경쟁은 아직 시도되지 않은 PENDING/0 행에서 시작한다.
        jdbc.update("""
                UPDATE email_delivery
                SET status = 'PENDING', attempt_count = 0, last_attempt_at = NULL, sent_at = NULL
                WHERE notification_id = ?
                """, notificationId);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
            Future<Integer> first = workers.submit(() -> claimAtSameTime(transaction, notificationId, ready, start));
            Future<Integer> second = workers.submit(() -> claimAtSameTime(transaction, notificationId, ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS)).isNotEqualTo(second.get(10, TimeUnit.SECONDS));
            assertThat(first.get()).isIn(0, 1);
            assertThat(second.get()).isIn(0, 1);
        }

        transaction.executeWithoutResult(status -> emailDeliveries.markFailed(notificationId));
        transaction.executeWithoutResult(status -> {
            entityManager.find(Owner.class, ownerId, LockModeType.PESSIMISTIC_WRITE);
            notificationCreation.createEntitlementExpiryAlert(
                    ownerId, finalExpiresAt, 7, NOTIFIED_AT.plusDays(2), false);
        });
        assertThat(jdbc.queryForMap("SELECT status, attempt_count FROM email_delivery WHERE notification_id = ?",
                notificationId))
                .containsEntry("status", "FAILED")
                .containsEntry("attempt_count", 1);
    }

    /** B의 RR 스냅샷이 같은 알림을 아직 보지 못한 상태에서 A가 커밋해도 B가 정상 중복 처리한다. */
    @Test
    void findsAlertCommittedByAnotherTransactionAfterItsSnapshotRead() throws Exception {
        long ownerId = createOwner();
        LocalDateTime finalExpiresAt = LocalDateTime.of(2026, 12, 21, 9, 0);
        String eventKey = "entitlement:expires:20261221T090000000000:days:7";
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        CountDownLatch bSnapshotEstablished = new CountDownLatch(1);
        CountDownLatch aCommitted = new CountDownLatch(1);

        try (ExecutorService worker = Executors.newSingleThreadExecutor()) {
            Future<?> b = worker.submit(() -> transaction.executeWithoutResult(status -> {
                // 일반 조회로 B 트랜잭션의 일관 읽기 스냅샷을 먼저 만든다. 이 시점에는 행이 없다.
                List<Long> beforeA = jdbc.query("SELECT id FROM notification WHERE owner_id = ? AND event_key = ?",
                        (rs, rowNum) -> rs.getLong("id"), ownerId, eventKey);
                assertThat(beforeA).isEmpty();
                bSnapshotEstablished.countDown();
                try {
                    if (!aCommitted.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("A 트랜잭션 커밋을 기다리지 못했습니다.");
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("B 트랜잭션 대기가 중단되었습니다.", interrupted);
                }

                // 이용권 처리 경로처럼 점주를 먼저 잠근 뒤 알림을 조회·생성한다.
                entityManager.find(Owner.class, ownerId, LockModeType.PESSIMISTIC_WRITE);
                notificationCreation.createEntitlementExpiryAlert(
                        ownerId, finalExpiresAt, 7, NOTIFIED_AT, true);
            }));

            assertThat(bSnapshotEstablished.await(10, TimeUnit.SECONDS)).isTrue();
            try {
                // A는 별도 트랜잭션에서 동일한 서비스 호출을 끝내므로 반환 시점에 커밋되어 있다.
                new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                    entityManager.find(Owner.class, ownerId, LockModeType.PESSIMISTIC_WRITE);
                    notificationCreation.createEntitlementExpiryAlert(
                            ownerId, finalExpiresAt, 7, NOTIFIED_AT, true);
                });
            } finally {
                aCommitted.countDown();
            }
            b.get(15, TimeUnit.SECONDS);
        }

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE owner_id = ? AND event_key = ?",
                Long.class, ownerId, eventKey)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM email_delivery d
                JOIN notification n ON n.id = d.notification_id
                WHERE n.owner_id = ? AND n.event_key = ?
                """, Long.class, ownerId, eventKey)).isEqualTo(1L);
    }

    private int claimAtSameTime(TransactionTemplate transaction, long notificationId,
                                CountDownLatch ready, CountDownLatch start) throws InterruptedException {
        ready.countDown();
        if (!start.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("동시 발송 선점 시작 신호를 기다리지 못했습니다.");
        }
        Integer result = transaction.execute(status -> emailDeliveries.claimInitialAttempt(notificationId, NOTIFIED_AT));
        if (result == null) {
            throw new IllegalStateException("발송 선점 결과가 없습니다.");
        }
        return result;
    }

    /** 공유 테스트 스키마에서 이 클래스가 만든 데이터와 로그인만 정리한다. */
    @AfterEach
    void removeFixtures() {
        for (LoginSessions.Login login : logins) {
            sessions.revoke(login.principal());
        }
        for (long ownerId : owners) {
            jdbc.update("DELETE FROM email_delivery WHERE notification_id IN "
                    + "(SELECT id FROM notification WHERE owner_id = ?)", ownerId);
            jdbc.update("DELETE FROM notification WHERE owner_id = ?", ownerId);
            jdbc.update("DELETE FROM staff_assignment WHERE staff_id IN (SELECT id FROM staff WHERE owner_id = ?)", ownerId);
            jdbc.update("DELETE FROM staff WHERE owner_id = ?", ownerId);
            jdbc.update("DELETE FROM store WHERE owner_id = ?", ownerId);
            jdbc.update("DELETE FROM owner WHERE id = ?", ownerId);
        }
    }

    private long createOwner() {
        String email = UUID.randomUUID() + "@example.test";
        jdbc.update("""
                INSERT INTO owner (email, signup_method, password_hash, display_name, created_at, updated_at)
                VALUES (?, 'EMAIL', 'test-hash', '알림 테스트 점주', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, email);
        long ownerId = jdbc.queryForObject("SELECT id FROM owner WHERE email = ?", Long.class, email);
        owners.add(ownerId);
        return ownerId;
    }

    private long createStore(long ownerId, String name) {
        jdbc.update("""
                INSERT INTO store (owner_id, name, created_at, updated_at)
                VALUES (?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, ownerId, name);
        return jdbc.queryForObject("SELECT id FROM store WHERE owner_id = ? AND name = ?", Long.class, ownerId, name);
    }

    /** 실제 점원·배정과 인증 버전을 사용해 역할 거절을 검증한다. */
    private long createStaff(long ownerId) {
        long storeId = createStore(ownerId, "알림 권한 테스트 점포");
        String loginId = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO staff(owner_id, login_id, password_hash, display_name, created_at, updated_at)
                VALUES (?, ?, 'test-hash', '알림 테스트 점원', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, ownerId, loginId);
        long staffId = jdbc.queryForObject("SELECT id FROM staff WHERE login_id = ?", Long.class, loginId);
        jdbc.update("""
                INSERT INTO staff_assignment(staff_id, store_id, can_view_dashboard, can_correct_receipt, created_at, updated_at)
                VALUES (?, ?, false, false, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, staffId, storeId);
        return staffId;
    }

    /** 알림 생성기와 독립적으로 조회·읽음 시나리오에 필요한 행을 적재한다. */
    private long createAlert(long ownerId, Long storeId, NotificationType type, boolean visible, LocalDateTime readAt) {
        String eventKey = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO notification (owner_id, store_id, type_code, event_key, notified_at, header_visible, read_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, ownerId, storeId, type.name(), eventKey, NOTIFIED_AT, visible, readAt);
        return jdbc.queryForObject("SELECT id FROM notification WHERE owner_id = ? AND event_key = ?",
                Long.class, ownerId, eventKey);
    }

    private LocalDateTime readAt(long notificationId) {
        return jdbc.queryForObject("SELECT read_at FROM notification WHERE id = ?", LocalDateTime.class, notificationId);
    }

    private LoginSessions.Login startLogin(long accountId, AccountRole role) {
        LoginSessions.Login login = sessions.start(accountId, role);
        logins.add(login);
        return login;
    }

    private String authorization(LoginSessions.Login login) {
        return "Bearer " + tokens.issue(login.principal()).accessToken();
    }
}
