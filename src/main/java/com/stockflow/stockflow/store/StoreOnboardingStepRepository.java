package com.stockflow.stockflow.store;

import org.springframework.data.jpa.repository.JpaRepository;

/** 첫 설정 단계의 기본 저장 및 조회를 제공한다. */
public interface StoreOnboardingStepRepository extends JpaRepository<StoreOnboardingStep, Long> {
}
