package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.StoreUsageDay;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** 점포별 업무일 마감 상태를 조회하고 저장한다. */
public interface StoreUsageDayRepository extends JpaRepository<StoreUsageDay, Long> {

    Optional<StoreUsageDay> findByStore_IdAndBusinessDate(long storeId, LocalDate businessDate);

    /** 현재 마감 상태인 한국 업무일만 기간 내에서 조회한다. */
    @Query("""
        SELECT day.businessDate FROM StoreUsageDay day
        WHERE day.store.id = :storeId AND day.closedAt IS NOT NULL
          AND day.businessDate >= :from AND day.businessDate < :until
        """)
    List<LocalDate> findClosedBusinessDates(long storeId, LocalDate from, LocalDate until);
}
