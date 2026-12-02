package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.Item;
import org.springframework.data.jpa.repository.JpaRepository;

/** 품목의 기본 저장 및 조회를 제공한다. */
public interface ItemRepository extends JpaRepository<Item, Long> {
}
