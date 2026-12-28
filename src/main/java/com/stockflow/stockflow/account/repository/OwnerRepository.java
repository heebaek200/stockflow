package com.stockflow.stockflow.account.repository;

import com.stockflow.stockflow.account.entity.Owner;
import org.springframework.data.jpa.repository.JpaRepository;

/** 점주의 기본 저장 및 조회를 제공한다. */
public interface OwnerRepository extends JpaRepository<Owner, Long> {
    /** 언어 설정으로 결제 상태 등 다른 계정 변경을 덮어쓰지 않는다. */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("UPDATE Owner o SET o.preferredLanguage=:language, o.updatedAt=LOCAL DATETIME WHERE o.id=:id")
    int updatePreferredLanguage(@org.springframework.data.repository.query.Param("id") long id,
            @org.springframework.data.repository.query.Param("language") String language);
}
