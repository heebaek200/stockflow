package com.stockflow.stockflow.account.repository;

import com.stockflow.stockflow.account.entity.Owner;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

/** 점주의 기본 저장 및 조회를 제공한다. */
public interface OwnerRepository extends JpaRepository<Owner, Long> {
    /** 탈퇴와 점포 생성을 같은 점주 행으로 직렬화한다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Owner> findLockedById(long id);
}
