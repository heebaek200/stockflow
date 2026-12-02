package com.stockflow.stockflow.account.repository;

import com.stockflow.stockflow.account.entity.Staff;
import org.springframework.data.jpa.repository.JpaRepository;

/** 점원의 기본 저장 및 조회를 제공한다. */
public interface StaffRepository extends JpaRepository<Staff, Long> {
}
