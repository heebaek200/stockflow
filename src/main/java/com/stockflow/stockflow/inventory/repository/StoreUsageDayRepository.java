package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.StoreUsageDay;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** 점포별 업무일 마감 상태를 조회하고 저장한다. */
public interface StoreUsageDayRepository extends JpaRepository<StoreUsageDay, Long> {

    Optional<StoreUsageDay> findByStore_IdAndBusinessDate(long storeId, LocalDate businessDate);
}
