package com.stockflow.stockflow.billing.repository;

import com.stockflow.stockflow.billing.entity.Entitlement;
import org.springframework.data.jpa.repository.JpaRepository;

/** 이용권의 기본 저장 및 조회를 제공한다. */
public interface EntitlementRepository extends JpaRepository<Entitlement, Long> {
}
