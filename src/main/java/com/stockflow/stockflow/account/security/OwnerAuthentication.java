package com.stockflow.stockflow.account.security;

import jakarta.persistence.EntityManager;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 보호 요청과 갱신이 점주의 최신 커밋된 인증 버전을 확인하도록 한다. */
@Component
public class OwnerAuthentication {
    private final EntityManager entities;

    public OwnerAuthentication(EntityManager entities) {
        this.entities = entities;
    }

    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public Long currentVersion(long id) {
        List<Long> versions = entities.createQuery("""
                SELECT o.authVersion FROM Owner o WHERE o.id = :id
                """, Long.class)
                .setParameter("id", id).getResultList();
        return versions.isEmpty() ? null : versions.getFirst();
    }
}
