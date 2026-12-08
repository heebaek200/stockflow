package com.stockflow.stockflow.recommendation.repository;

import com.stockflow.stockflow.recommendation.entity.ItemReorderSetting;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

/** 품목별 추천 설정을 조회하고 저장한다. */
public interface ItemReorderSettingRepository extends JpaRepository<ItemReorderSetting, Long> {

    Optional<ItemReorderSetting> findByItem_Id(long itemId);

    /** 품목 행을 잠근 뒤 최신 설정 행을 잠금 조회한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<ItemReorderSetting> findLockedByItem_Id(long itemId);
}