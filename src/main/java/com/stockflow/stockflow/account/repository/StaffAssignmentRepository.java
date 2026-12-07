package com.stockflow.stockflow.account.repository;

import com.stockflow.stockflow.account.entity.StaffAssignment;
import org.springframework.data.jpa.repository.JpaRepository;

/** 점원 배정의 기본 저장 및 조회를 제공한다. */
public interface StaffAssignmentRepository extends JpaRepository<StaffAssignment, Long> {
    /** 계정 행 잠금 이후 배정 행을 잠가 삭제와 배정 변경의 정합성을 유지한다. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT a FROM StaffAssignment a WHERE a.staff.id=:id")
    java.util.Optional<StaffAssignment> findForUpdate(@org.springframework.data.repository.query.Param("id") long id);
}
