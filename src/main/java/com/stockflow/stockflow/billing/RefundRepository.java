package com.stockflow.stockflow.billing;

import org.springframework.data.jpa.repository.JpaRepository;

/** 환불의 기본 저장 및 조회를 제공한다. */
public interface RefundRepository extends JpaRepository<Refund, Long> {
}
