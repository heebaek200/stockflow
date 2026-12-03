package com.stockflow.stockflow.recommendation.repository;

import com.stockflow.stockflow.recommendation.entity.ItemReorderSetting;
import org.springframework.data.jpa.repository.JpaRepository;

/** 품목 추천 설정의 기본 저장 및 조회를 제공한다. */
public interface ItemReorderSettingRepository extends JpaRepository<ItemReorderSetting, Long> {
}
