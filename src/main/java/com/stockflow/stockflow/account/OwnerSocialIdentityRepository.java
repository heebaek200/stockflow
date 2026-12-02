package com.stockflow.stockflow.account;

import org.springframework.data.jpa.repository.JpaRepository;

/** 점주 소셜 식별자의 기본 저장 및 조회를 제공한다. */
public interface OwnerSocialIdentityRepository extends JpaRepository<OwnerSocialIdentity, Long> {
}
