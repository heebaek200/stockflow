package com.stockflow.stockflow.notification;

import org.springframework.data.jpa.repository.JpaRepository;

/** 알림의 기본 저장 및 조회를 제공한다. */
public interface NotificationRepository extends JpaRepository<Notification, Long> {
}
