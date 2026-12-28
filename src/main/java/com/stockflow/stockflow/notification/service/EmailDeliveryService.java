package com.stockflow.stockflow.notification.service;

import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow.notification.entity.EmailDelivery;
import com.stockflow.stockflow.notification.entity.Notification;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/** 알림 이메일을 한 번 발송하고 SMTP 접수 결과를 기록한다. */
@Slf4j
@Service
public class EmailDeliveryService {

    private final EmailDeliveryStateService deliveryState;
    private final JavaMailSender mailSender;
    private final Clock clock;
    private final String mailFrom;

    public EmailDeliveryService(EmailDeliveryStateService deliveryState, JavaMailSender mailSender,
                                Clock clock, AuthSettings settings) {
        this.deliveryState = deliveryState;
        this.mailSender = mailSender;
        this.clock = clock;
        this.mailFrom = settings.mailFrom();
    }

    /** 이미 처리된 발송 행은 건너뛰고 최초 SMTP 시도 결과만 저장한다. */
    public void sendIfPending(long notificationId) {
        LocalDateTime attemptedAt = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        if (!deliveryState.claimInitialAttempt(notificationId, attemptedAt)) {
            return;
        }

        EmailDelivery delivery = deliveryState.findForSending(notificationId)
                .orElseThrow(() -> new IllegalStateException("이메일 발송 행이 없습니다."));
        if (mailFrom == null || mailFrom.isBlank()) {
            deliveryState.markFailed(notificationId);
            return;
        }

        SimpleMailMessage message = buildMessage(delivery.getNotification());
        message.setFrom(mailFrom);
        try {
            mailSender.send(message);
            if (deliveryState.markSent(notificationId, attemptedAt) != 1) {
                throw new IllegalStateException("이메일 발송 성공 상태를 저장하지 못했습니다.");
            }
        } catch (MailException failure) {
            deliveryState.markFailed(notificationId);
            // SMTP 예외에 자격 증명이나 수신 주소가 포함될 수 있어 상세 내용을 기록하지 않는다.
            log.warn("알림 이메일 SMTP 발송 실패: notificationId={}", notificationId);
        }
    }

    /** 업무 유형별 제목과 필수 점주·점포 정보를 포함한 텍스트 메일을 구성한다. */
    private static SimpleMailMessage buildMessage(Notification notification) {
        return NotificationEmailTemplates.render(notification);
    }
}
