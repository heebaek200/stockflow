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
import java.net.URI;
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
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

class EmailDeliveryServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-14T01:00:00Z");
    private static final LocalDateTime NOW_UTC = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);

    /** SMTP 발송 성공 시 메일 내용과 SENT 상태, 시도 시각을 기록한다. */
    @Test
    void sendsStockNotificationAndRecordsSuccess() {
        EmailDeliveryStateService deliveries = mock(EmailDeliveryStateService.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        EmailDelivery delivery = stockDelivery();
        when(deliveries.claimInitialAttempt(10L, NOW_UTC)).thenReturn(true);
        when(deliveries.findForSending(10L)).thenReturn(Optional.of(delivery));
        when(deliveries.markSent(10L, NOW_UTC)).thenReturn(1);
        EmailDeliveryService service = service(deliveries, mailSender);

        service.sendIfPending(10L);

        ArgumentCaptor<SimpleMailMessage> message = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(message.capture());
        assertThat(message.getValue().getFrom()).isEqualTo("stockflow@example.test");
        assertThat(message.getValue().getTo()).containsExactly("owner@example.test");
        assertThat(message.getValue().getSubject()).contains("재고 부족");
        assertThat(message.getValue().getText())
                .contains("점주 표시 이름: 테스트 점주", "가입 방식: EMAIL", "계정 ID: 1", "점포: 테스트 매장");
        verify(deliveries).markSent(10L, NOW_UTC);
        verify(deliveries, never()).markFailed(10L);
    }

    /** 이용권 메일은 7일 문구와 점주 계정의 모든 점포 적용 안내를 포함한다. */
    @Test
    void includesAccountWideExpiryInformationInEntitlementEmail() {
        EmailDeliveryStateService deliveries = mock(EmailDeliveryStateService.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        EmailDelivery delivery = expiryDelivery();
        when(deliveries.claimInitialAttempt(10L, NOW_UTC)).thenReturn(true);
        when(deliveries.findForSending(10L)).thenReturn(Optional.of(delivery));
        when(deliveries.markSent(10L, NOW_UTC)).thenReturn(1);
        EmailDeliveryService service = service(deliveries, mailSender);

        service.sendIfPending(10L);

        ArgumentCaptor<SimpleMailMessage> message = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(message.capture());
        assertThat(message.getValue().getSubject()).contains("이용권 만료");
        assertThat(message.getValue().getText()).contains(
                "가입 방식: GOOGLE", "이용권 만료 1주일 전입니다.", "점주 계정 전체의 모든 점포에 적용됩니다.");
        verify(deliveries).markSent(10L, NOW_UTC);
    }

    /** SMTP 실패는 같은 발송 행에 FAILED로 기록하고 예외를 재시도하지 않는다. */
    @Test
    void recordsFailureWhenSmtpRejectsMessage() {
        EmailDeliveryStateService deliveries = mock(EmailDeliveryStateService.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        EmailDelivery delivery = stockDelivery();
        when(deliveries.claimInitialAttempt(10L, NOW_UTC)).thenReturn(true);
        when(deliveries.findForSending(10L)).thenReturn(Optional.of(delivery));
        org.mockito.Mockito.doThrow(new MailSendException("SMTP unavailable"))
                .when(mailSender).send(any(SimpleMailMessage.class));
        EmailDeliveryService service = service(deliveries, mailSender);

        service.sendIfPending(10L);

        verify(deliveries).markFailed(10L);
        verify(deliveries, never()).markSent(10L, NOW_UTC);
    }

    /** 이미 시도했거나 발송된 행은 중복 이메일을 보내지 않는다. */
    @Test
    void skipsDeliveryWhenAttemptWasAlreadyClaimed() {
        EmailDeliveryStateService deliveries = mock(EmailDeliveryStateService.class);
        JavaMailSender mailSender = mock(JavaMailSender.class);
        when(deliveries.claimInitialAttempt(10L, NOW_UTC)).thenReturn(false);
        EmailDeliveryService service = service(deliveries, mailSender);

        service.sendIfPending(10L);

        verify(mailSender, never()).send(any(SimpleMailMessage.class));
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

        verify(mailSender, org.mockito.Mockito.times(1)).send(any(SimpleMailMessage.class));
        verify(deliveries).markSent(10L, NOW_UTC);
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
        when(owner.getPreferredLanguage()).thenReturn("ko");
        when(store.getName()).thenReturn("테스트 매장");
        when(notification.getTypeCode()).thenReturn(NotificationType.STOCK_SHORTAGE);
        when(notification.getOwner()).thenReturn(owner);
        when(notification.getStore()).thenReturn(store);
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
        when(owner.getPreferredLanguage()).thenReturn("ko");
        when(notification.getTypeCode()).thenReturn(NotificationType.ENTITLEMENT_EXPIRY);
        when(notification.getEventKey()).thenReturn("entitlement:expires:20261221T090000000000:days:7");
        when(notification.getOwner()).thenReturn(owner);
        when(delivery.getNotification()).thenReturn(notification);
        return delivery;
    }
}
