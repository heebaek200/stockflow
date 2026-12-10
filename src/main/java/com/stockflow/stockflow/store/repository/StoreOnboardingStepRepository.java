package com.stockflow.stockflow.store.repository;

import com.stockflow.stockflow.store.entity.StoreOnboardingStep;
import com.stockflow.stockflow.store.enums.OnboardingStepCode;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;

/** 첫 설정 단계의 기본 저장 및 조회를 제공한다. */
public interface StoreOnboardingStepRepository extends JpaRepository<StoreOnboardingStep, Long> {

    List<StoreOnboardingStep> findAllByStore_Id(long storeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<StoreOnboardingStep> findByStore_IdAndStepCode(long storeId, OnboardingStepCode stepCode);

}
