package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.StockMovement;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.List;
import java.util.Optional;

/** 재고 변동의 기본 저장 및 조회를 제공한다. */
public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {

    /** 초기 재고와 단위 변경을 검사할 때 가장 최근에 기록된 변동을 확인한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<StockMovement> findFirstByStockBalance_IdOrderByBalanceVersionDesc(long balanceId);

    /** 조회를 시작할 때 읽은 현재고 버전까지만 버전 오름차순으로 반환한다. */
    List<StockMovement> findByStockBalance_IdAndBalanceVersionGreaterThanAndBalanceVersionLessThanEqualOrderByBalanceVersionAsc(
            long balanceId, long afterVersion, long currentVersion);

}
