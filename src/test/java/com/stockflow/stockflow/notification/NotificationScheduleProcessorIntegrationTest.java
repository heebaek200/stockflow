package com.stockflow.stockflow.notification;

import com.stockflow.stockflow.account.OwnerFixture;


import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.billing.dto.EntitlementExpiryCandidate;
import com.stockflow.stockflow.billing.repository.EntitlementRepository;
import com.stockflow.stockflow.inventory.dto.StockDeductionRequest;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.inventory.repository.StockBalanceRepository;
import com.stockflow.stockflow.inventory.service.StockDeductionService;
import com.stockflow.stockflow.notification.dto.StockAlertCandidate;
import com.stockflow.stockflow.notification.entity.Notification;
import com.stockflow.stockflow.notification.enums.NotificationType;
import com.stockflow.stockflow.notification.event.NotificationEmailRequested;
import com.stockflow.stockflow.notification.repository.NotificationRepository;
import com.stockflow.stockflow.notification.service.EntitlementExpiryProcessor;
import com.stockflow.stockflow.notification.service.NotificationCreationService;
import com.stockflow.stockflow.notification.service.NotificationEmailListener;
import com.stockflow.stockflow.notification.service.PendingEmailDeliveryScheduler;
import com.stockflow.stockflow.notification.service.StockAlertProcessor;
import com.stockflow.stockflow.notification.service.StockAlertScheduleService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import java.time.LocalTime;
import java.time.LocalDate;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 예약 후보를 읽은 뒤 별도 트랜잭션의 변경을 커밋하고 최신 값으로 처리하는 통합 테스트다. */
@SpringBootTest(properties = "stockflow.auth.mail-from=stockflow-test@example.test")
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class NotificationScheduleProcessorIntegrationTest {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");
    private static final Instant NOW = Instant.parse("2026-12-15T00:00:00Z");
    private static final LocalDateTime NOW_UTC = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);

    @Autowired JdbcTemplate jdbc;
    @MockitoSpyBean StockBalanceRepository balances;
    @MockitoSpyBean ItemRepository items;
    @Autowired EntitlementRepository entitlements;
    @Autowired StockDeductionService deductions;
    @Autowired StockAlertProcessor stockProcessor;
    @Autowired StockAlertScheduleService stockSchedule;
    @Autowired EntitlementExpiryProcessor entitlementProcessor;
    @Autowired NotificationCreationService notificationCreation;
    @Autowired PendingEmailDeliveryScheduler pendingEmailScheduler;
    @Autowired NotificationEmailListener notificationEmailListener;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired EntityManager entityManager;
    @MockitoBean JavaMailSender mailSender;
    @MockitoSpyBean Clock clock;
    @MockitoSpyBean NotificationRepository notifications;

    private final List<Long> owners = new ArrayList<>();
    private TransactionTemplate transaction;

    @BeforeEach
    void fixClock() {
        doReturn(NOW).when(clock).instant();
        when(mailSender.createMimeMessage())
                .thenAnswer(invocation -> new MimeMessage(Session.getInstance(new Properties())));
        transaction = new TransactionTemplate(transactionManager);
    }

    /** 후보 조회 후 2개에서 12개로 입고되면 오래된 부족 후보를 버린다. */
    @Test
    void skipsShortageCandidateWhenStockIsReceivedBeforeProcessing() {
        StockFixture fixture = createStockFixture(2, 5L, null, true, true);
        StockAlertCandidate candidate = findStockCandidate(fixture);

        transaction.executeWithoutResult(status ->
                jdbc.update("UPDATE stock_balance SET quantity = 12 WHERE id = ?", fixture.balanceId()));
        stockProcessor.processStockAlert(candidate.ownerId(), candidate.storeId(), candidate.itemId());

        assertThat(notificationCount(fixture.ownerId(), "STOCK_SHORTAGE")).isZero();
        assertThat(emailDeliveryCount(fixture.ownerId())).isZero();
    }

    /** 후보 조회 뒤 이메일만 끄면 최신 채널 설정대로 헤더 알림만 만든다. */
    @Test
    void usesLatestChannelSettingsWhenEmailIsDisabledBeforeProcessing() {
        StockFixture fixture = createStockFixture(2, 5L, null, true, true);
        transaction.executeWithoutResult(status -> jdbc.update(
                "UPDATE stock_balance SET updated_at = ? WHERE id = ?", NOW_UTC.minusDays(1), fixture.balanceId()));
        StockAlertCandidate candidate = findStockCandidate(fixture);
        assertThat(notificationCount(fixture.ownerId(), "STOCK_SHORTAGE")).isZero();

        transaction.executeWithoutResult(status ->
                jdbc.update("UPDATE store SET stock_email_enabled = false WHERE id = ?", fixture.storeId()));
        stockProcessor.processStockAlert(candidate.ownerId(), candidate.storeId(), candidate.itemId());

        assertThat(notificationCount(fixture.ownerId(), "STOCK_SHORTAGE")).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM notification
                WHERE owner_id = ? AND type_code = 'STOCK_SHORTAGE' AND header_visible = true
                """, Long.class, fixture.ownerId())).isEqualTo(1L);
        assertThat(emailDeliveryCount(fixture.ownerId())).isZero();
    }

    /** 한국 오전 9시와 9시 1분 중복 실행은 당일 한 건으로 합치고, 다음 날은 새 날짜로 재알림한다. */
    @Test
    void scheduledRunsDeduplicateSameDayAndNotifyAgainTheNextDay() {
        StockFixture fixture = createStockFixture(2, 5L, null, true, false);
        jdbc.update("UPDATE store SET stock_alert_time = '09:00:00' WHERE id = ?", fixture.storeId());

        doReturn(NOW.minusSeconds(60)).when(clock).instant();
        stockSchedule.createDueStockAlerts();
        assertThat(notificationCount(fixture.ownerId(), "STOCK_SHORTAGE")).isZero();

        doReturn(NOW).when(clock).instant();
        org.mockito.Mockito.when(mailSender.createMimeMessage())
                .thenAnswer(invocation -> new MimeMessage(Session.getInstance(new Properties())));
        assertThat(clock.instant()).isEqualTo(NOW);
        assertThat(findStockCandidate(fixture).storeId()).isEqualTo(fixture.storeId());
        stockSchedule.createDueStockAlerts();
        assertThat(notificationCount(fixture.ownerId(), "STOCK_SHORTAGE")).isEqualTo(1);

        doReturn(NOW.plusSeconds(60)).when(clock).instant();
        stockSchedule.createDueStockAlerts();
        assertThat(notificationCount(fixture.ownerId(), "STOCK_SHORTAGE")).isEqualTo(1);

        String todayKey = stockEventKey(fixture.storeId(), fixture.itemId(), NOW);
        assertThat(jdbc.queryForList("SELECT event_key FROM notification WHERE owner_id = ?",
                String.class, fixture.ownerId())).containsExactly(todayKey);
        assertThat(emailDeliveryCount(fixture.ownerId())).isZero();

        transaction.executeWithoutResult(status ->
                jdbc.update("UPDATE store SET stock_email_enabled = true WHERE id = ?", fixture.storeId()));
        doReturn(NOW.plusSeconds(86_400)).when(clock).instant();
        stockSchedule.createDueStockAlerts();
        assertThat(notificationCount(fixture.ownerId(), "STOCK_SHORTAGE")).isEqualTo(2);

        String tomorrowKey = stockEventKey(fixture.storeId(), fixture.itemId(), NOW.plusSeconds(86_400));
        assertThat(jdbc.queryForList("SELECT event_key FROM notification WHERE owner_id = ? ORDER BY id",
                String.class, fixture.ownerId())).containsExactly(todayKey, tomorrowKey);
        assertThat(emailDeliveryCount(fixture.ownerId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM email_delivery d
                JOIN notification n ON n.id = d.notification_id
                WHERE n.owner_id = ? AND n.event_key = ?
                """, Long.class, fixture.ownerId(), tomorrowKey)).isEqualTo(1L);
    }

    /** 서로 다른 점포의 예약 재알림이 동시에 저장돼도 두 부족 알림을 모두 커밋한다. */
    @Test
    void allowsConcurrentScheduledStockAlertsAcrossStores() throws Exception {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification", Long.class)).isZero();
        StockFixture first = createStockFixture(2, 5L, null, true, false);
        StockFixture second = createStockFixture(2, 5L, null, true, false);

        runAtNotificationSaveBarrier(
                () -> stockProcessor.processStockAlert(first.ownerId(), first.storeId(), first.itemId()),
                () -> stockProcessor.processStockAlert(second.ownerId(), second.storeId(), second.itemId()));

        assertThat(notificationCount(first.ownerId(), "STOCK_SHORTAGE")).isEqualTo(1);
        assertThat(notificationCount(second.ownerId(), "STOCK_SHORTAGE")).isEqualTo(1);
    }

    /** 출고와 같은 점포의 재알림이 겹쳐도 교착 없이 두 점포 알림을 모두 처리한다. */
    @Test
    void completesIssueAndScheduledAlertsWithoutDeadlockAcrossStores() throws Exception {
        Instant yesterdayAt2359 = LocalDateTime.of(2026, 12, 14, 23, 59)
                .atZone(BUSINESS_ZONE).toInstant();
        Instant todayAt2359 = LocalDateTime.of(2026, 12, 15, 23, 59)
                .atZone(BUSINESS_ZONE).toInstant();
        doReturn(yesterdayAt2359).when(clock).instant();

        StockFixture first = createStockFixture(8, 5L, 7L, true, false);
        StockFixture second = createStockFixture(8, 5L, 7L, true, false);
        jdbc.update("UPDATE store SET stock_alert_time = '23:59:00' WHERE id IN (?, ?)",
                first.storeId(), second.storeId());
        stockProcessor.processStockAlert(first.ownerId(), first.storeId(), first.itemId());
        stockProcessor.processStockAlert(second.ownerId(), second.storeId(), second.itemId());

        String yesterdayFirstExcess = stockEventKey(first.storeId(), first.itemId(),
                NotificationType.STOCK_EXCESS, yesterdayAt2359);
        String yesterdaySecondExcess = stockEventKey(second.storeId(), second.itemId(),
                NotificationType.STOCK_EXCESS, yesterdayAt2359);
        assertThat(notificationEventKeys(first.ownerId())).containsExactly(yesterdayFirstExcess);
        assertThat(notificationEventKeys(second.ownerId())).containsExactly(yesterdaySecondExcess);

        doReturn(todayAt2359).when(clock).instant();
        StockAlertCandidate firstCandidate = new StockAlertCandidate(first.ownerId(), first.storeId(),
                first.itemId(), NotificationType.STOCK_EXCESS, true, false);
        StockAlertCandidate secondCandidate = new StockAlertCandidate(second.ownerId(), second.storeId(),
                second.itemId(), NotificationType.STOCK_EXCESS, true, false);
        // 후보 조회 순서를 A → B로 고정해 출고와 A 재알림의 잠금 경합을 재현한다.
        doReturn(List.of(firstCandidate, secondCandidate)).when(balances).findStockAlertsDueBefore(1439);

        CountDownLatch issueWaitingToSave = new CountDownLatch(1);
        CountDownLatch resumeIssue = new CountDownLatch(1);
        CountDownLatch schedulerWaitingForItem = new CountDownLatch(1);
        doAnswer(invocation -> {
            Notification notification = invocation.getArgument(0);
            if (notification.getStore().getId().equals(first.storeId())
                    && notification.getTypeCode() == NotificationType.STOCK_SHORTAGE) {
                issueWaitingToSave.countDown();
                if (!resumeIssue.await(20, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("출고 저장 재개 신호를 기다리지 못했습니다.");
                }
            }
            entityManager.persist(notification);
            return notification;
        }).when(notifications).save(any(Notification.class));
        doAnswer(invocation -> {
            if (Thread.currentThread().getName().equals("scheduled-stock-alert")) {
                schedulerWaitingForItem.countDown();
            }
            long storeId = invocation.getArgument(0);
            long itemId = invocation.getArgument(1);
            List<Item> lockedItems = entityManager.createQuery("""
                    SELECT i FROM Item i WHERE i.store.id = :storeId AND i.id = :itemId
                    """, Item.class)
                    .setParameter("storeId", storeId)
                    .setParameter("itemId", itemId)
                    .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                    .getResultList();
            return lockedItems.stream().findFirst();
        }).when(items).findLockedByStore_IdAndId(anyLong(), anyLong());

        AccountPrincipal principal = new AccountPrincipal(first.ownerId(), AccountRole.OWNER, "test-session");
        createEntitlement(first.ownerId(), expiryAtKoreaDaysFromNow(7));
        try (ExecutorService issueWorker = Executors.newSingleThreadExecutor();
             ExecutorService scheduleWorker = Executors.newSingleThreadExecutor(task ->
                     new Thread(task, "scheduled-stock-alert"))) {
            Future<?> issueResult = issueWorker.submit(() -> deductions.createIssue(principal, first.storeId(), null,
                    new StockDeductionRequest.Issue(first.itemId(), 4, false)));
            if (!issueWaitingToSave.await(10, TimeUnit.SECONDS)) {
                issueResult.get(1, TimeUnit.SECONDS);
                throw new AssertionError("출고가 알림 저장 단계에 도달하지 않았습니다.");
            }

            Future<?> scheduleResult = scheduleWorker.submit(stockSchedule::createDueStockAlerts);
            assertThat(schedulerWaitingForItem.await(10, TimeUnit.SECONDS)).isTrue();
            resumeIssue.countDown();
            issueResult.get(20, TimeUnit.SECONDS);
            scheduleResult.get(20, TimeUnit.SECONDS);
        } finally {
            resumeIssue.countDown();
        }

        assertThat(balanceQuantity(first)).isEqualTo(4);
        assertThat(balanceQuantity(second)).isEqualTo(8);
        assertThat(notificationEventKeys(first.ownerId()))
                .containsExactlyInAnyOrder(yesterdayFirstExcess,
                        stockEventKey(first.storeId(), first.itemId(), NotificationType.STOCK_SHORTAGE, todayAt2359));
        assertThat(notificationEventKeys(second.ownerId()))
                .containsExactlyInAnyOrder(yesterdaySecondExcess,
                        stockEventKey(second.storeId(), second.itemId(), NotificationType.STOCK_EXCESS, todayAt2359));

        doReturn(todayAt2359.plusSeconds(60)).when(clock).instant();
        stockSchedule.createDueStockAlerts();
        assertThat(balanceQuantity(first)).isEqualTo(4);
        assertThat(balanceQuantity(second)).isEqualTo(8);
        assertThat(notificationEventKeys(first.ownerId())).hasSize(2);
        assertThat(notificationEventKeys(second.ownerId())).hasSize(2);
    }

    /** 서로 다른 점주의 이용권 만료 알림이 동시에 저장돼도 두 알림과 이메일 대기를 커밋한다. */
    @Test
    void allowsConcurrentEntitlementExpiryAlertsAcrossOwners() throws Exception {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification", Long.class)).isZero();
        long firstOwner = createOwner();
        long secondOwner = createOwner();
        createEntitlement(firstOwner, expiryAtKoreaDaysFromNow(7));
        createEntitlement(secondOwner, expiryAtKoreaDaysFromNow(7));

        runAtNotificationSaveBarrier(
                () -> entitlementProcessor.processEntitlementExpiry(firstOwner),
                () -> entitlementProcessor.processEntitlementExpiry(secondOwner));

        assertThat(notificationCount(firstOwner, "ENTITLEMENT_EXPIRY")).isEqualTo(1);
        assertThat(notificationCount(secondOwner, "ENTITLEMENT_EXPIRY")).isEqualTo(1);
        assertThat(emailDeliveryCount(firstOwner)).isEqualTo(1);
        assertThat(emailDeliveryCount(secondOwner)).isEqualTo(1);
    }

    /** 후보 조회 후 최종 만료일이 30일 연장되면 과거 만료일의 알림을 만들지 않는다. */
    @Test
    void skipsOldExpiryCandidateAfterEntitlementIsExtended() {
        long ownerId = createOwner();
        LocalDateTime oldExpiry = expiryAtKoreaDaysFromNow(7);
        long paymentId = createEntitlement(ownerId, oldExpiry);
        EntitlementExpiryCandidate candidate = findEntitlementCandidate(ownerId);

        LocalDateTime extendedExpiry = expiryAtKoreaDaysFromNow(37);
        transaction.executeWithoutResult(status -> jdbc.update(
                "UPDATE entitlement SET expires_at = ? WHERE payment_id = ?", extendedExpiry, paymentId));
        entitlementProcessor.processEntitlementExpiry(candidate.ownerId());

        assertThat(notificationCount(ownerId, "ENTITLEMENT_EXPIRY")).isZero();
        assertThat(emailDeliveryCount(ownerId)).isZero();
    }

    /** 후보 조회 후 최종 이용권이 성공 환불되면 남은 최종 만료일의 3일 전 알림만 만든다. */
    @Test
    void usesRemainingFinalExpiryAfterLatestEntitlementIsRefunded() {
        long ownerId = createOwner();
        LocalDateTime threeDayExpiry = expiryAtKoreaDaysFromNow(3);
        LocalDateTime sevenDayExpiry = expiryAtKoreaDaysFromNow(7);
        createEntitlement(ownerId, threeDayExpiry);
        long latestPaymentId = createEntitlement(ownerId, sevenDayExpiry);
        EntitlementExpiryCandidate candidate = findEntitlementCandidate(ownerId);

        transaction.executeWithoutResult(status -> insertSuccessfulRefund(latestPaymentId));
        entitlementProcessor.processEntitlementExpiry(candidate.ownerId());

        String expectedEventKey = entitlementEventKey(threeDayExpiry, 3);
        assertThat(jdbc.queryForList("""
                SELECT event_key FROM notification
                WHERE owner_id = ? AND type_code = 'ENTITLEMENT_EXPIRY'
                """, String.class, ownerId)).containsExactly(expectedEventKey);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM notification
                WHERE owner_id = ? AND event_key LIKE '%:days:7'
                """, Long.class, ownerId)).isZero();
    }

    /** 리스너가 놓친 PENDING/0만 복구 발송하고 다른 상태는 재발송하지 않는다. */
    @Test
    void recoverySchedulerSendsOnlyUnattemptedPendingDeliveries() {
        StockFixture fixture = createStockFixture(2, 5L, null, true, true);
        long pendingZeroId = createEmailNotification(fixture, "pending-zero", "PENDING", 0);
        long sentId = createEmailNotification(fixture, "sent", "SENT", 1);
        long failedId = createEmailNotification(fixture, "failed", "FAILED", 1);
        long pendingOneId = createEmailNotification(fixture, "pending-one", "PENDING", 1);

        // 알림 리스너는 호출하지 않고 복구 스케줄러만 실행한다.
        pendingEmailScheduler.sendUnattemptedEmails();

        org.mockito.Mockito.verify(mailSender, org.mockito.Mockito.times(1))
                .send(org.mockito.ArgumentMatchers.any(MimeMessage.class));
        assertDeliveryState(pendingZeroId, "SENT", 1);
        assertDeliveryState(sentId, "SENT", 1);
        assertDeliveryState(failedId, "FAILED", 1);
        assertDeliveryState(pendingOneId, "PENDING", 1);

        // 복구 스케줄러를 다시 실행해도 완료·실패·이미 선점한 행은 호출 대상이 아니다.
        pendingEmailScheduler.sendUnattemptedEmails();
        org.mockito.Mockito.verify(mailSender, org.mockito.Mockito.times(1))
                .send(org.mockito.ArgumentMatchers.any(MimeMessage.class));
    }

    /** 알림 커밋 이벤트가 같은 발송 서비스로 이어져 SMTP 접수와 SENT/1을 기록한다. */
    @Test
    void committedNotificationEventSendsEmailAndRecordsSentState() {
        StockFixture fixture = createStockFixture(2, 5L, null, true, true);
        LocalDate businessDate = NOW.atZone(BUSINESS_ZONE).toLocalDate();
        String eventKey = "stock:" + fixture.storeId() + ":item:" + fixture.itemId()
                + ":STOCK_SHORTAGE:" + businessDate;

        stockProcessor.processStockAlert(fixture.ownerId(), fixture.storeId(), fixture.itemId());

        Long notificationId = jdbc.queryForObject(
                "SELECT id FROM notification WHERE owner_id = ? AND event_key = ?",
                Long.class, fixture.ownerId(), eventKey);
        assertDeliveryState(notificationId, "SENT", 1);
        org.mockito.Mockito.verify(mailSender, org.mockito.Mockito.times(1))
                .send(org.mockito.ArgumentMatchers.any(MimeMessage.class));
    }

    /** 발송 전에 재고가 정상으로 돌아와도 메일은 알림 판정의 근거를 표시한다. */
    @Test
    void usesThePersistedSnapshotWhenStockChangesBeforeDelivery() throws Exception {
        StockFixture fixture = createStockFixture(2, 5L, null, true, true);

        transaction.executeWithoutResult(status -> {
            stockProcessor.processStockAlert(fixture.ownerId(), fixture.storeId(), fixture.itemId());
            jdbc.update("UPDATE stock_balance SET quantity = 12 WHERE id = ?", fixture.balanceId());
            jdbc.update("UPDATE item SET name = '변경 품목', shortage_threshold = 3 WHERE id = ?", fixture.itemId());
        });

        ArgumentCaptor<MimeMessage> outgoing = ArgumentCaptor.forClass(MimeMessage.class);
        org.mockito.Mockito.verify(mailSender).send(outgoing.capture());
        MimeMessage message = outgoing.getValue();
        MimeMultipart related = (MimeMultipart) message.getContent();
        MimeMultipart alternative = (MimeMultipart) related.getBodyPart(0).getContent();
        assertThat((String) alternative.getBodyPart(1).getContent())
                .contains("경합 테스트 품목", "2개", "5개", "알림 생성 당시",
                        "알림 생성 시각 (한국 시간): 2026-12-15 09:00:00")
                .doesNotContain("변경 품목", "12개", "3개");
    }

    @Test
    void snapshotConstraintRejectsUnsupportedAndLowercaseUnits() {
        StockFixture fixture = createStockFixture(2, 5L, null, true, true);
        long notificationId = createEmailNotification(fixture, "stock-unit-check", "PENDING", 0);

        String update = """
                UPDATE email_delivery
                   SET stock_item_name = '테스트 품목'
                     , stock_quantity = 2
                     , stock_threshold = 5
                     , stock_base_unit = ?
                 WHERE notification_id = ?
                """;
        for (String unit : List.of("EA", "G", "ML")) {
            assertThat(jdbc.update(update, unit, notificationId)).isEqualTo(1);
        }
        for (String unit : List.of("ea", "BOX")) {
            assertThatThrownBy(() -> jdbc.update(update, unit, notificationId))
                    .isInstanceOf(DataAccessException.class)
                    .hasMessageContaining("ck_email_delivery_stock_snapshot");
        }
    }

    @Test
    void keepsUncertainSmtpAttemptForOperatorsWithoutResending() {
        StockFixture fixture = createStockFixture(2, 5L, null, true, true);
        long notificationId = createEmailNotification(fixture, "smtp-uncertain", "PENDING", 0);
        doThrow(new MailSendException("SMTP reply unavailable")).when(mailSender).send(any(MimeMessage.class));

        pendingEmailScheduler.sendUnattemptedEmails();
        pendingEmailScheduler.sendUnattemptedEmails();

        assertDeliveryState(notificationId, "PENDING", 1);
        verify(mailSender, times(1)).send(any(MimeMessage.class));
    }

    /** 이벤트 리스너와 복구 스케줄러가 같은 행을 동시에 집어도 SMTP는 한 번만 호출한다. */
    @Test
    void eventAndRecoveryPathsSendOnlyOnceWhenTheyOverlap() throws Exception {
        StockFixture fixture = createStockFixture(2, 5L, null, true, true);
        long notificationId = createEmailNotification(fixture, "overlapping-paths", "PENDING", 0);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
            Future<?> eventPath = workers.submit(() -> runAtSameTime(ready, start,
                    () -> notificationEmailListener.sendAfterNotificationCommit(
                            new NotificationEmailRequested(notificationId))));
            Future<?> recoveryPath = workers.submit(() -> runAtSameTime(ready, start,
                    pendingEmailScheduler::sendUnattemptedEmails));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            eventPath.get(10, TimeUnit.SECONDS);
            recoveryPath.get(10, TimeUnit.SECONDS);
        }

        org.mockito.Mockito.verify(mailSender, org.mockito.Mockito.times(1))
                .send(org.mockito.ArgumentMatchers.any(MimeMessage.class));
        assertDeliveryState(notificationId, "SENT", 1);
    }

    @AfterEach
    void cleanFixtures() {
        for (long ownerId : owners) {
            jdbc.update("DELETE FROM email_delivery WHERE notification_id IN "
                    + "(SELECT id FROM notification WHERE owner_id = ?)", ownerId);
            jdbc.update("DELETE FROM notification WHERE owner_id = ?", ownerId);
            jdbc.update("DELETE FROM stock_movement WHERE stock_balance_id IN "
                    + "(SELECT id FROM stock_balance WHERE store_id IN "
                    + "(SELECT id FROM store WHERE owner_id = ?))", ownerId);
            jdbc.update("DELETE FROM stock_balance WHERE store_id IN (SELECT id FROM store WHERE owner_id = ?)", ownerId);
            jdbc.update("DELETE FROM item WHERE store_id IN (SELECT id FROM store WHERE owner_id = ?)", ownerId);
            jdbc.update("DELETE FROM store WHERE owner_id = ?", ownerId);
            jdbc.update("DELETE FROM refund WHERE payment_id IN (SELECT id FROM payment WHERE owner_id = ?)", ownerId);
            jdbc.update("DELETE FROM entitlement WHERE owner_id = ?", ownerId);
            jdbc.update("DELETE FROM payment WHERE owner_id = ?", ownerId);
            jdbc.update("DELETE FROM owner WHERE id = ?", ownerId);
        }
    }

    private StockFixture createStockFixture(long quantity, Long shortage, Long overstock,
                                            boolean headerEnabled, boolean emailEnabled) {
        long ownerId = createOwner();
        String storeName = "schedule-test-" + UUID.randomUUID();
        jdbc.update("""
                INSERT INTO store (owner_id, name, stock_alert_time, stock_header_enabled, stock_email_enabled,
                                   created_at, updated_at)
                VALUES (?, ?, '00:00:00', ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, ownerId, storeName, headerEnabled, emailEnabled);
        long storeId = jdbc.queryForObject("SELECT id FROM store WHERE owner_id = ? AND name = ?",
                Long.class, ownerId, storeName);
        jdbc.update("""
                INSERT INTO item (store_id, name, base_unit, item_kind, shortage_threshold, overstock_threshold,
                                  created_at, updated_at)
                VALUES (?, '경합 테스트 품목', 'EA', 'INGREDIENT', ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, storeId, shortage, overstock);
        long itemId = jdbc.queryForObject("SELECT id FROM item WHERE store_id = ?", Long.class, storeId);
        jdbc.update("""
                INSERT INTO stock_balance (store_id, item_id, quantity, version, created_at, updated_at)
                VALUES (?, ?, ?, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, storeId, itemId, quantity);
        long balanceId = jdbc.queryForObject("SELECT id FROM stock_balance WHERE store_id = ? AND item_id = ?",
                Long.class, storeId, itemId);
        return new StockFixture(ownerId, storeId, itemId, balanceId);
    }

    private StockAlertCandidate findStockCandidate(StockFixture fixture) {
        LocalTime nowKorea = NOW.atZone(BUSINESS_ZONE).toLocalTime();
        int currentMinute = nowKorea.toSecondOfDay() / 60;
        List<StockAlertCandidate> candidates = balances.findStockAlertsDueBefore(currentMinute);
        return candidates.stream()
                .filter(candidate -> candidate.ownerId() == fixture.ownerId()
                        && candidate.storeId() == fixture.storeId()
                        && candidate.itemId() == fixture.itemId())
                .findFirst()
                .orElseThrow(() -> new AssertionError("재고 알림 후보를 찾지 못했습니다. " + candidates));
    }

    private EntitlementExpiryCandidate findEntitlementCandidate(long ownerId) {
        return entitlements.findLatestFutureExpiresAtByOwner(NOW_UTC).stream()
                .filter(candidate -> candidate.ownerId() == ownerId)
                .findFirst()
                .orElseThrow(() -> new AssertionError("이용권 만료 후보를 찾지 못했습니다."));
    }

    private long createOwner() {
        String email = UUID.randomUUID() + "@example.test";
        jdbc.update("""
                INSERT INTO owner (id, email, signup_method, password_hash, display_name, created_at, updated_at)
                VALUES (?, ?, 'EMAIL', 'test-hash', '스케줄 경합 테스트', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, OwnerFixture.nextId(jdbc), email);
        long ownerId = jdbc.queryForObject("SELECT id FROM owner WHERE email = ?", Long.class, email);
        owners.add(ownerId);
        return ownerId;
    }

    private long createEmailNotification(StockFixture fixture, String keySuffix,
                                         String status, int attemptCount) {
        String eventKey = "recovery-test:" + fixture.storeId() + ":" + keySuffix;
        jdbc.update("""
                INSERT INTO notification (owner_id, store_id, item_id, type_code, event_key,
                                          notified_at, header_visible)
                VALUES (?, ?, ?, 'STOCK_SHORTAGE', ?, ?, false)
                """, fixture.ownerId(), fixture.storeId(), fixture.itemId(), eventKey, NOW_UTC);
        long notificationId = jdbc.queryForObject(
                "SELECT id FROM notification WHERE owner_id = ? AND event_key = ?",
                Long.class, fixture.ownerId(), eventKey);
        jdbc.update("""
                INSERT INTO email_delivery (notification_id, status, attempt_count)
                VALUES (?, ?, ?)
                """, notificationId, status, attemptCount);
        return notificationId;
    }

    private void assertDeliveryState(long notificationId, String expectedStatus, int expectedAttemptCount) {
        assertThat(jdbc.queryForMap("""
                SELECT status, attempt_count FROM email_delivery WHERE notification_id = ?
                """, notificationId))
                .containsEntry("status", expectedStatus)
                .containsEntry("attempt_count", expectedAttemptCount);
    }

    private static void runAtSameTime(CountDownLatch ready, CountDownLatch start, Runnable task) {
        ready.countDown();
        try {
            if (!start.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("동시 발송 시작 신호를 기다리지 못했습니다.");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("동시 발송 테스트가 중단되었습니다.", interrupted);
        }
        task.run();
    }

    private void runAtNotificationSaveBarrier(Runnable first, Runnable second) throws Exception {
        CyclicBarrier bothSavingAlerts = new CyclicBarrier(2);
        doAnswer(invocation -> {
            bothSavingAlerts.await(20, TimeUnit.SECONDS);
            Notification notification = invocation.getArgument(0);
            entityManager.persist(notification);
            return notification;
        }).when(notifications).save(any(Notification.class));

        try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
            Future<?> firstResult = workers.submit(first);
            Future<?> secondResult = workers.submit(second);
            firstResult.get(40, TimeUnit.SECONDS);
            secondResult.get(40, TimeUnit.SECONDS);
        }
    }

    private long createEntitlement(long ownerId, LocalDateTime expiresAt) {
        String key = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO payment (owner_id, provider_code, request_key, merchant_order_id, amount, status,
                                     requested_at, approved_at)
                VALUES (?, 'KAKAOPAY', ?, ?, 10000, 'APPROVED', ?, ?)
                """, ownerId, key, key, NOW_UTC, NOW_UTC);
        long paymentId = jdbc.queryForObject("SELECT id FROM payment WHERE owner_id = ? AND request_key = ?",
                Long.class, ownerId, key);
        jdbc.update("""
                INSERT INTO entitlement (owner_id, payment_id, acquired_at, starts_at, expires_at)
                VALUES (?, ?, ?, ?, ?)
                """, ownerId, paymentId, NOW_UTC.minusDays(1), NOW_UTC.minusDays(1), expiresAt);
        return paymentId;
    }

    private void insertSuccessfulRefund(long paymentId) {
        String suffix = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO refund (payment_id, request_key, portone_idempotency_key, amount, status,
                                    requested_at, resolved_at)
                VALUES (?, ?, ?, 10000, 'SUCCEEDED', ?, ?)
                """, paymentId, "refund-" + suffix, "refund-provider-" + suffix, NOW_UTC, NOW_UTC);
    }

    private static LocalDateTime expiryAtKoreaDaysFromNow(int days) {
        return NOW.atZone(BUSINESS_ZONE).toLocalDate().plusDays(days)
                .atTime(9, 0).atZone(BUSINESS_ZONE).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    private long notificationCount(long ownerId, String type) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE owner_id = ? AND type_code = ?",
                Long.class, ownerId, type);
    }

    private List<String> notificationEventKeys(long ownerId) {
        return jdbc.queryForList("SELECT event_key FROM notification WHERE owner_id = ? ORDER BY event_key",
                String.class, ownerId);
    }

    private long balanceQuantity(StockFixture fixture) {
        return jdbc.queryForObject("SELECT quantity FROM stock_balance WHERE id = ?", Long.class,
                fixture.balanceId());
    }

    private long emailDeliveryCount(long ownerId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM email_delivery d
                JOIN notification n ON n.id = d.notification_id
                WHERE n.owner_id = ?
                """, Long.class, ownerId);
    }

    private static String entitlementEventKey(LocalDateTime expiresAt, int daysBefore) {
        return "entitlement:expires:" + expiresAt.format(java.time.format.DateTimeFormatter
                .ofPattern("uuuuMMdd'T'HHmmssSSSSSS")) + ":days:" + daysBefore;
    }

    private static String stockEventKey(long storeId, long itemId, Instant at) {
        return stockEventKey(storeId, itemId, NotificationType.STOCK_SHORTAGE, at);
    }

    private static String stockEventKey(long storeId, long itemId, NotificationType type, Instant at) {
        return "stock:" + storeId + ":item:" + itemId + ":" + type.name() + ":"
                + at.atZone(BUSINESS_ZONE).toLocalDate();
    }

    private record StockFixture(long ownerId, long storeId, long itemId, long balanceId) {
    }
}
