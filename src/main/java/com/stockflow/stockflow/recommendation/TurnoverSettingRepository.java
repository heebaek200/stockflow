package com.stockflow.stockflow.recommendation;

import org.springframework.data.jpa.repository.JpaRepository;

/** 회전율 설정의 기본 저장 및 조회를 제공한다. */
public interface TurnoverSettingRepository extends JpaRepository<TurnoverSetting, Long> {
}
