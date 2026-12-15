package com.stockflow.stockflow.store.repository;

import com.stockflow.stockflow.store.entity.Store;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;

/** 점포의 기본 저장 및 조회를 제공한다. */
public interface StoreRepository extends JpaRepository<Store, Long> {

    Page<Store> findAllByOwnerIdOrderByCreatedAtDescIdDesc(long ownerId, PageRequest pageRequest);

    Optional<Store> findByIdAndOwnerId(long storeId, long ownerA);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Store> findLockedByIdAndOwnerId(long storeId, long ownerId);

    /** 재알림 처리 중 점포 설정 변경을 막고 출고 알림의 외래키 확인은 허용한다. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    Optional<Store> findForStockAlertByIdAndOwnerId(long storeId, long ownerId);
}
