package com.stockflow.stockflow.inventory;

import org.springframework.data.jpa.repository.JpaRepository;

/** 실사의 기본 저장 및 조회를 제공한다. */
public interface StocktakeRepository extends JpaRepository<Stocktake, Long> {
}
