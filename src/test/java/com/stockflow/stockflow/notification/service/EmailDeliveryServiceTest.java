package com.stockflow.stockflow.notification.service;


import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.enums.SignupMethod;
import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow.notification.entity.EmailDelivery;
import com.stockflow.stockflow.notification.entity.Notification;
import com.stockflow.stockflow.notification.enums.NotificationType;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.notification.entity.StockMailSnapshot;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import java.net.URI;
import java.util.Properties;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

class EmailDeliveryServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-14T01:00:00Z");
    private static final LocalDateTime NOW_UTC = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);

    /** SMTP 발송 성공 시 메일 내용과 SENT 상태, 시도 시각을 기록한다. */
    @Test
    void sendsStockNotificationAndRecordsSuccess() throws Exception {
        EmailDeliveryStateService deliveries = mock(EmailDeliveryStateService.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        EmailDelivery delivery = stockDelivery();
        when(delivery.stockSnapshot()).thenReturn(new StockMailSnapshot("종이컵 <대>", 2, 5, InventoryUnit.EA));
        when(deliveries.claimInitialAttempt(10L, NOW_UTC)).thenReturn(true);
        when(deliveries.findForSending(10L)).thenReturn(Optional.of(delivery));
        when(deliveries.markSent(10L, NOW_UTC)).thenReturn(1);
        EmailDeliveryService service = service(deliveries, mailSender);

        service.sendIfPending(10L);

        MimeMessage message = capture(mailSender);
        assertThat(message.getFrom()).extracting(Object::toString).containsExactly("stockflow@example.test");
        assertThat(message.getAllRecipients()).extracting(Object::toString).containsExactly("owner@example.test");
        assertThat(message.getSubject()).contains("재고 부족");
        assertThat(body(message, 0))
                .contains("점주 표시 이름: 테스트 점주", "가입 방식: 직접 가입", "계정 ID: 1", "점포명: 테스트 매장",
                        "품목명: 종이컵 <대>", "현재고: 2개", "부족 기준: 5개",
                        "알림 생성 시각 (한국 시간): 2026-12-14 10:00:00");
        assertThat(body(message, 1)).contains("종이컵 &lt;대&gt;", "cid:stockflow-logo", "#fff1df",
                "알림 생성 시각 (한국 시간): 2026-12-14 10:00:00");
        verify(deliveries).markSent(10L, NOW_UTC);
        verify(deliveries, never()).markFailed(10L);
    }

    /** 이용권 메일은 7일 문구와 점주 계정의 모든 점포 적용 안내를 포함한다. */
    @Test
    void includesAccountWideExpiryInformationInEntitlementEmail() throws Exception {
        EmailDeliveryStateService deliveries = mock(EmailDeliveryStateService.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        EmailDelivery delivery = expiryDelivery();
        when(deliveries.claimInitialAttempt(10L, NOW_UTC)).thenReturn(true);
        when(deliveries.findForSending(10L)).thenReturn(Optional.of(delivery));
        when(deliveries.markSent(10L, NOW_UTC)).thenReturn(1);
        EmailDeliveryService service = service(deliveries, mailSender);

        service.sendIfPending(10L);

        MimeMessage message = capture(mailSender);
        assertThat(message.getSubject()).contains("이용권 만료");
        assertThat(body(message, 0)).contains(
                "가입 방식: Google", "이용권 만료 1주일 전입니다.", "점주 계정 전체의 모든 점포에 적용됩니다.");
        verify(deliveries).markSent(10L, NOW_UTC);
    }

    @Test
    void preservesClaimWhenSmtpAcceptanceIsUncertain() {
        EmailDeliveryStateService deliveries = mock(EmailDeliveryStateService.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        EmailDelivery delivery = stockDelivery();
        when(deliveries.claimInitialAttempt(10L, NOW_UTC)).thenReturn(true);
        when(deliveries.findForSending(10L)).thenReturn(Optional.of(delivery));
        org.mockito.Mockito.doThrow(new MailSendException("SMTP unavailable"))
                .when(mailSender).send(any(MimeMessage.class));
        EmailDeliveryService service = service(deliveries, mailSender);

        service.sendIfPending(10L);

        verify(mailSender).send(any(MimeMessage.class));
        verify(deliveries, never()).markFailed(10L);
        verify(deliveries, never()).markSent(10L, NOW_UTC);
    }

    @Test
    void recordsFailureWhenDeliveryCannotBeReadAfterClaim() {
        EmailDeliveryStateService deliveries = mock(EmailDeliveryStateService.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        when(deliveries.claimInitialAttempt(10L, NOW_UTC)).thenReturn(true);
        when(deliveries.findForSending(10L)).thenThrow(new IllegalStateException("invalid snapshot"));

        service(deliveries, mailSender).sendIfPending(10L);

        verify(deliveries).markFailed(10L);
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    @Test
    void recordsFailureWhenMimePreparationFailsBeforeSmtp() {
        EmailDeliveryStateService deliveries = mock(EmailDeliveryStateService.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        EmailDelivery delivery = stockDelivery();
        when(deliveries.claimInitialAttempt(10L, NOW_UTC)).thenReturn(true);
        when(deliveries.findForSending(10L)).thenReturn(Optional.of(delivery));
        EmailDeliveryService service = service(deliveries, mailSender);
        when(mailSender.createMimeMessage()).thenThrow(new IllegalStateException("cannot prepare MIME"));

        service.sendIfPending(10L);

        verify(deliveries).markFailed(10L);
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    /** 이미 시도했거나 발송된 행은 중복 이메일을 보내지 않는다. */
    @Test
    void skipsDeliveryWhenAttemptWasAlreadyClaimed() {
        EmailDeliveryStateService deliveries = mock(EmailDeliveryStateService.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        when(deliveries.claimInitialAttempt(10L, NOW_UTC)).thenReturn(false);
        EmailDeliveryService service = service(deliveries, mailSender);

        service.sendIfPending(10L);

        verify(mailSender, never()).send(any(MimeMessage.class));
        verify(deliveries, never()).findForSending(10L);
    }

    /** 두 서비스 인스턴스가 동시에 실행돼도 저장소의 원자 선점 결과에 따라 한 번만 SMTP를 호출한다. */
    @Test
    void concurrentServiceInstancesSendOnlyForTheSuccessfulClaim() throws Exception {
        EmailDeliveryStateService deliveries = mock(EmailDeliveryStateService.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        EmailDelivery delivery = stockDelivery();
        when(deliveries.claimInitialAttempt(10L, NOW_UTC)).thenAnswer(invocation ->
                claimed.compareAndSet(false, true));
        when(deliveries.findForSending(10L)).thenReturn(Optional.of(delivery));
        when(deliveries.markSent(10L, NOW_UTC)).thenReturn(1);
        EmailDeliveryService firstInstance = service(deliveries, mailSender);
        EmailDeliveryService secondInstance = service(deliveries, mailSender);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
            Future<?> first = workers.submit(() -> sendAtSameTime(firstInstance, ready, start));
            Future<?> second = workers.submit(() -> sendAtSameTime(secondInstance, ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        }

        verify(mailSender, org.mockito.Mockito.times(1)).send(any(MimeMessage.class));
        verify(deliveries).markSent(10L, NOW_UTC);
    }

    @Test
    void sendsLegacyPendingStockMailWithAccountInformation() throws Exception {
        EmailDeliveryStateService deliveries = mock(EmailDeliveryStateService.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        EmailDelivery delivery = stockDelivery();
        when(deliveries.claimInitialAttempt(10L, NOW_UTC)).thenReturn(true);
        when(deliveries.findForSending(10L)).thenReturn(Optional.of(delivery));
        when(deliveries.markSent(10L, NOW_UTC)).thenReturn(1);

        service(deliveries, mailSender).sendIfPending(10L);

        MimeMessage message = capture(mailSender);
        assertThat(body(message, 0)).contains("점포명: 테스트 매장").doesNotContain("현재고");
        assertThat(body(message, 1)).contains("StockFlow").doesNotContain("부족 기준");
    }

    private static MimeMessage capture(JavaMailSender mailSender) {
        ArgumentCaptor<MimeMessage> message = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(message.capture());
        return message.getValue();
    }

    private static String body(MimeMessage message, int index) throws Exception {
        MimeMultipart related = (MimeMultipart) message.getContent();
        MimeMultipart alternative = (MimeMultipart) related.getBodyPart(0).getContent();
        return (String) alternative.getBodyPart(index).getContent();
    }

    private final AtomicBoolean claimed = new AtomicBoolean();

    private static void sendAtSameTime(EmailDeliveryService service, CountDownLatch ready,
                                       CountDownLatch start) {
        ready.countDown();
        try {
            if (!start.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("동시 발송 테스트 시작 신호를 기다리지 못했습니다.");
            }
            service.sendIfPending(10L);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("동시 발송 테스트가 중단됐습니다.", interrupted);
        }
    }

    private static EmailDeliveryService service(EmailDeliveryStateService deliveries, JavaMailSender sender) {
        when(sender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage(Session.getInstance(new Properties())));
        AuthSettings settings = new AuthSettings(URI.create("https://localhost"), null, null, null,
                "stockflow@example.test", null);
        return new EmailDeliveryService(deliveries, sender, Clock.fixed(NOW, ZoneOffset.UTC), settings);
    }

    private static EmailDelivery stockDelivery() {
        Owner owner = mock(Owner.class);
        Store store = mock(Store.class);
        Notification notification = mock(Notification.class);
        EmailDelivery delivery = mock(EmailDelivery.class);
        when(owner.getId()).thenReturn(1L);
        when(owner.getEmail()).thenReturn("owner@example.test");
        when(owner.getDisplayName()).thenReturn("테스트 점주");
        when(owner.getSignupMethod()).thenReturn(SignupMethod.EMAIL);
        when(store.getName()).thenReturn("테스트 매장");
        when(notification.getTypeCode()).thenReturn(NotificationType.STOCK_SHORTAGE);
        when(notification.getOwner()).thenReturn(owner);
        when(notification.getStore()).thenReturn(store);
        when(notification.getNotifiedAt()).thenReturn(NOW_UTC);
        when(delivery.getNotification()).thenReturn(notification);
        return delivery;
    }

    private static EmailDelivery expiryDelivery() {
        Owner owner = mock(Owner.class);
        Notification notification = mock(Notification.class);
        EmailDelivery delivery = mock(EmailDelivery.class);
        when(owner.getId()).thenReturn(1L);
        when(owner.getEmail()).thenReturn("owner@example.test");
        when(owner.getDisplayName()).thenReturn("테스트 점주");
        when(owner.getSignupMethod()).thenReturn(SignupMethod.GOOGLE);
        when(notification.getTypeCode()).thenReturn(NotificationType.ENTITLEMENT_EXPIRY);
        when(notification.getEventKey()).thenReturn("entitlement:expires:20261221T090000000000:days:7");
        when(notification.getOwner()).thenReturn(owner);
        when(delivery.getNotification()).thenReturn(notification);
        return delivery;
    }
}
