package com.stockflow.stockflow.ordering.repository;

import com.stockflow.stockflow.ordering.entity.Supplier;
import org.springframework.data.jpa.repository.JpaRepository;

/** 거래처의 기본 저장 및 조회를 제공한다. */
public interface SupplierRepository extends JpaRepository<Supplier, Long> {
}
