package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.Stocktake;
import org.springframework.data.jpa.repository.JpaRepository;

/** 실사의 기본 저장 및 조회를 제공한다. */
public interface StocktakeRepository extends JpaRepository<Stocktake, Long> {
}
