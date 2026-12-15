package com.stockflow.stockflow.notification.event;

/** 커밋된 알림의 이메일 발송 요청이다. */
public record NotificationEmailRequested(long notificationId) {
}
