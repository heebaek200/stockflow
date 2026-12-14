package com.stockflow.stockflow.notification.service;

import com.stockflow.stockflow.notification.event.NotificationEmailRequested;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** 알림 트랜잭션 커밋 이후 이메일을 발송한다. */
@Component
public class NotificationEmailListener {
    private static final Logger LOGGER = LoggerFactory.getLogger(NotificationEmailListener.class);

    private final EmailDeliveryService deliveries;

    public NotificationEmailListener(EmailDeliveryService deliveries) {
        this.deliveries = deliveries;
    }

    /** 재고·결제 업무가 성공적으로 커밋된 알림만 SMTP로 전달한다. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void sendAfterNotificationCommit(NotificationEmailRequested event) {
        try {
            deliveries.sendIfPending(event.notificationId());
        } catch (RuntimeException failure) {
            // 이미 커밋된 업무 결과를 SMTP 후처리 오류로 실패 응답처럼 보이지 않게 한다.
            // 상세 예외에는 메일 주소 또는 SMTP 자격 증명이 포함될 수 있어 기록하지 않는다.
            LOGGER.error("알림 이메일 후처리 실패: notificationId={}", event.notificationId());
        }
    }
}
