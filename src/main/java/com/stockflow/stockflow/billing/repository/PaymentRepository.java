package com.stockflow.stockflow.billing.repository;

import com.stockflow.stockflow.billing.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;

/** 결제의 기본 저장 및 조회를 제공한다. */
public interface PaymentRepository extends JpaRepository<Payment, Long> {
}
