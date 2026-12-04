package com.stockflow.stockflow.account.repository;

import com.stockflow.stockflow.account.entity.OwnerSocialIdentity;
import com.stockflow.stockflow.account.enums.SocialProvider;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** 점주 소셜 식별자의 기본 저장 및 조회를 제공한다. */
public interface OwnerSocialIdentityRepository extends JpaRepository<OwnerSocialIdentity, Long> {
    Optional<OwnerSocialIdentity> findByProviderCodeAndProviderSubject(SocialProvider provider, String subject);
}
