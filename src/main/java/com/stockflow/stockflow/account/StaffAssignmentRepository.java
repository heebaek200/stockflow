package com.stockflow.stockflow.account;

import org.springframework.data.jpa.repository.JpaRepository;

/** 점원 배정의 기본 저장 및 조회를 제공한다. */
public interface StaffAssignmentRepository extends JpaRepository<StaffAssignment, Long> {
}
