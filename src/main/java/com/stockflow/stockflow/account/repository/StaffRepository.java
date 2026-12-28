package com.stockflow.stockflow.account.repository;

import com.stockflow.stockflow.account.entity.Staff;
import org.springframework.data.jpa.repository.JpaRepository;

/** 점원의 기본 저장 및 조회를 제공한다. */
public interface StaffRepository extends JpaRepository<Staff, Long> {
    /** 본인 언어만 갱신하고 비밀번호·로그인 버전·배정은 변경하지 않는다. */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("UPDATE Staff s SET s.preferredLanguage=:language, s.updatedAt=LOCAL DATETIME WHERE s.id=:id AND s.deletedAt IS NULL")
    int updatePreferredLanguage(@org.springframework.data.repository.query.Param("id") long id,
            @org.springframework.data.repository.query.Param("language") String language);

    /** 삭제 계정도 포함해 DB의 로그인 ID 비교 규칙으로 중복을 조회한다. */
    boolean existsByLoginId(String loginId);

    /** 변경·삭제 경합을 계정 행에서 직렬화한다. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT s FROM Staff s WHERE s.id=:id AND s.deletedAt IS NULL")
    java.util.Optional<Staff> findActiveForUpdate(@org.springframework.data.repository.query.Param("id") long id);
}
