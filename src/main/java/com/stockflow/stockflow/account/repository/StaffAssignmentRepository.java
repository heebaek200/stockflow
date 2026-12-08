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

    /** 회수된 배정도 포함하되 삭제 계정과 소유 범위 밖의 데이터는 제외한다. */
    @Query(value = """
            SELECT a FROM StaffAssignment a JOIN FETCH a.staff s JOIN FETCH a.store t
            WHERE s.owner.id=:ownerId AND s.deletedAt IS NULL AND t.owner.id=:ownerId
              AND (:storeId IS NULL OR t.id=:storeId) ORDER BY s.id DESC
            """, countQuery = """
            SELECT COUNT(a) FROM StaffAssignment a JOIN a.staff s JOIN a.store t
            WHERE s.owner.id=:ownerId AND s.deletedAt IS NULL AND t.owner.id=:ownerId
              AND (:storeId IS NULL OR t.id=:storeId)
            """)
    org.springframework.data.domain.Page<StaffAssignment> findOwnedPage(@Param("ownerId") long ownerId,
            @Param("storeId") Long storeId, org.springframework.data.domain.Pageable pageable);

    /** 인가 시 회수 여부와 소속 점포를 함께 검사하기 위해 현재 행을 조회한다. */
    @Query("SELECT a FROM StaffAssignment a JOIN FETCH a.staff s JOIN FETCH a.store WHERE s.id=:staffId AND s.deletedAt IS NULL")
    Optional<StaffAssignment> findCurrentByStaffId(@Param("staffId") long staffId);

    /** 해당 점포에서 삭제되지 않은 점원의 활성 배정을 조회한다. */
    Optional<StaffAssignment> findByStaff_IdAndStore_IdAndDeletedAtIsNullAndStaff_DeletedAtIsNull(
            long staffId, long storeId);

    /** 계정 행 잠금 이후 배정 행을 잠가 삭제와 배정 변경의 정합성을 유지한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM StaffAssignment a WHERE a.staff.id=:id")
    Optional<StaffAssignment> findForUpdate(@Param("id") long id);
}
