package com.stockflow.stockflow.account.repository;

import com.stockflow.stockflow.account.entity.Owner;
import org.springframework.data.jpa.repository.JpaRepository;

/** 점주의 기본 저장 및 조회를 제공한다. */
public interface OwnerRepository extends JpaRepository<Owner, Long> {
}
