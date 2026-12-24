package com.stockflow.stockflow.store.repository;

import com.stockflow.stockflow.store.entity.Store;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

/** 점포의 기본 저장 및 조회를 제공한다. */
public interface StoreRepository extends JpaRepository<Store, Long> {

    Page<Store> findAllByOwnerIdOrderByCreatedAtDescIdDesc(long ownerId, PageRequest pageRequest);

    Optional<Store> findByIdAndOwnerId(long storeId, long ownerA);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Store> findLockedByIdAndOwnerId(long storeId, long ownerId);

    /** 점포 잠금 후 논리 삭제·회수 행까지 포함해 삭제를 막는 첫 기록의 종류를 반환한다. */
    @NativeQuery("""
            SELECT CASE
                     WHEN EXISTS (SELECT 1 FROM store_onboarding_step WHERE store_id = :id AND step_code <> 'STORE_REGISTRATION') THEN '첫 설정'
                     WHEN EXISTS (SELECT 1 FROM staff_assignment WHERE store_id = :id) THEN '점원 배정'
                     WHEN EXISTS (SELECT 1 FROM item WHERE store_id = :id) THEN '품목'
                     WHEN EXISTS (SELECT 1 FROM store_usage_day WHERE store_id = :id) THEN '소비 입력 마감'
                     WHEN EXISTS (SELECT 1 FROM store_season WHERE store_id = :id) THEN '시즌'
                     WHEN EXISTS (SELECT 1 FROM handover_post WHERE store_id = :id) THEN '인수인계'
                     WHEN EXISTS (SELECT 1 FROM purchase_order WHERE store_id = :id) THEN '발주'
                     WHEN EXISTS (SELECT 1 FROM stock_receipt WHERE store_id = :id) THEN '실입고'
                     WHEN EXISTS (SELECT 1 FROM stock_balance WHERE store_id = :id) THEN '재고'
                     WHEN EXISTS (SELECT 1 FROM stock_receipt_request WHERE store_id = :id) THEN '실입고 요청'
                     WHEN EXISTS (SELECT 1 FROM stock_deduction_request WHERE store_id = :id) THEN '판매·출고 요청'
                     WHEN EXISTS (SELECT 1 FROM notification WHERE store_id = :id) THEN '알림'
                   END
            """)
    Optional<String> findDeletionBlocker(@Param("id") long storeId);

    /** 재알림 처리 중 점포 설정 변경을 막고 출고 알림의 외래키 확인은 허용한다. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    Optional<Store> findForStockAlertByIdAndOwnerId(long storeId, long ownerId);
}
