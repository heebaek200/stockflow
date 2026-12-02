package com.stockflow.stockflow.account;

import org.springframework.data.jpa.repository.JpaRepository;

/** 배정 변경 이력의 기본 저장 및 조회를 제공한다. */
public interface StaffAssignmentEventRepository extends JpaRepository<StaffAssignmentEvent, Long> {
}
