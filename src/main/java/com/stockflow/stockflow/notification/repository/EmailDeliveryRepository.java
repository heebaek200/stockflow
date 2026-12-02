package com.stockflow.stockflow.notification.repository;

import com.stockflow.stockflow.notification.entity.EmailDelivery;
import org.springframework.data.jpa.repository.JpaRepository;

/** 이메일 발송의 기본 저장 및 조회를 제공한다. */
public interface EmailDeliveryRepository extends JpaRepository<EmailDelivery, Long> {
}
