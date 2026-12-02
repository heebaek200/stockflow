package com.stockflow.stockflow.store;

import org.springframework.data.jpa.repository.JpaRepository;

/** 점포의 기본 저장 및 조회를 제공한다. */
public interface StoreRepository extends JpaRepository<Store, Long> {
}
