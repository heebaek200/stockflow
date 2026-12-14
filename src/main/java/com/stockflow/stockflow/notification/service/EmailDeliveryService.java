package com.stockflow.stockflow.notification.service;

import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.notification.entity.EmailDelivery;
import com.stockflow.stockflow.notification.entity.Notification;
import com.stockflow.stockflow.notification.enums.NotificationType;
import com.stockflow.stockflow.notification.repository.EmailDeliveryRepository;
import com.stockflow.stockflow.store.entity.Store;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 알림 이메일을 한 번 발송하고 SMTP 접수 결과를 기록한다. */
@Slf4j
@Service
public class EmailDeliveryService {

    private final EmailDeliveryRepository deliveries;
    private final JavaMailSender mailSender;
    private final Clock clock;
    private final String mailFrom;

    public EmailDeliveryService(EmailDeliveryRepository deliveries, JavaMailSender mailSender,
                                Clock clock, AuthSettings settings) {
        this.deliveries = deliveries;
        this.mailSender = mailSender;
        this.clock = clock;
        this.mailFrom = settings.mailFrom();
    }

    /** 이미 처리된 발송 행은 건너뛰고 최초 SMTP 시도 결과만 저장한다. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void sendIfPending(long notificationId) {
        LocalDateTime attemptedAt = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        if (deliveries.claimInitialAttempt(notificationId, attemptedAt) != 1) {
            return;
        }

        EmailDelivery delivery = deliveries.findForSendingByNotificationId(notificationId)
                .orElseThrow(() -> new IllegalStateException("이메일 발송 행이 없습니다."));
        if (mailFrom == null || mailFrom.isBlank()) {
            deliveries.markFailed(notificationId);
            return;
        }

        SimpleMailMessage message = buildMessage(delivery.getNotification());
        message.setFrom(mailFrom);
        try {
            mailSender.send(message);
            if (deliveries.markSent(notificationId, attemptedAt) != 1) {
                throw new IllegalStateException("이메일 발송 성공 상태를 저장하지 못했습니다.");
            }
        } catch (MailException failure) {
            deliveries.markFailed(notificationId);
            // SMTP 예외에 자격 증명이나 수신 주소가 포함될 수 있어 상세 내용을 기록하지 않는다.
            log.warn("알림 이메일 SMTP 발송 실패: notificationId={}", notificationId);
        }
    }

    /** 업무 유형별 제목과 필수 점주·점포 정보를 포함한 텍스트 메일을 구성한다. */
    private static SimpleMailMessage buildMessage(Notification notification) {
        Owner owner = notification.getOwner();
        Store store = notification.getStore();
        NotificationType type = notification.getTypeCode();
        String subject;
        String detail;

        if (type == NotificationType.STOCK_SHORTAGE) {
            subject = "재고 부족 알림 · " + store.getName();
            detail = "점포: " + store.getName();
        } else if (type == NotificationType.STOCK_EXCESS) {
            subject = "재고 과잉 알림 · " + store.getName();
            detail = "점포: " + store.getName();
        } else {
            int daysBefore = expiryDaysBefore(notification.getEventKey());
            subject = "이용권 만료 예정 알림";
            detail = (daysBefore == 7 ? "이용권 만료 1주일 전입니다." : "이용권이 " + daysBefore + "일 후 만료됩니다.")
                    + "\n이 안내는 점주 계정 전체의 모든 점포에 적용됩니다.";
        }

        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(owner.getEmail());
        message.setSubject(subject);
        message.setText("점주 표시 이름: " + owner.getDisplayName()
                + "\n가입 방식: " + owner.getSignupMethod().name()
                + "\n계정 ID: " + owner.getId()
                + "\n" + detail);
        return message;
    }

    /** 이용권 이벤트 키에서 계약된 사전 일수를 읽는다. */
    private static int expiryDaysBefore(String eventKey) {
        int marker = eventKey.lastIndexOf(":days:");
        if (marker < 0) {
            throw new IllegalStateException("이용권 만료 알림 키 형식이 올바르지 않습니다.");
        }
        return Integer.parseInt(eventKey.substring(marker + ":days:".length()));
    }
}
