package com.stockflow.stockflow.account.repository;

import com.stockflow.stockflow.account.entity.StaffAssignment;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 점원 배정의 기본 저장 및 조회를 제공한다. */
public interface StaffAssignmentRepository extends JpaRepository<StaffAssignment, Long> {

    /** 해당 점포에서 삭제되지 않은 점원의 활성 배정을 조회한다. */
    Optional<StaffAssignment> findByStaff_IdAndStore_IdAndDeletedAtIsNullAndStaff_DeletedAtIsNull(
            long staffId, long storeId);

    /** 계정 행 잠금 이후 배정 행을 잠가 삭제와 배정 변경의 정합성을 유지한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM StaffAssignment a WHERE a.staff.id=:id")
    Optional<StaffAssignment> findForUpdate(@Param("id") long id);
}
