package com.stockflow.stockflow.account.security;


import java.util.List;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 캐시나 요청 트랜잭션의 과거 스냅샷을 사용하지 않고 점원의 최신 인증 버전을 읽는다. */
@Component
public class StaffAuthentication {
    private final EntityManager entities;

    public StaffAuthentication(EntityManager entities) { this.entities = entities; }

    /** 삭제·부재 계정은 null이며 DB 장애는 호출자에게 전파해 인증을 닫는다. */
    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public Long currentVersion(long id) {
        List<Long> versions = entities.createQuery("""
                SELECT s.authVersion FROM Staff s
                WHERE s.id = :id AND s.deletedAt IS NULL
                AND EXISTS (SELECT o.id FROM Owner o WHERE o.id = s.owner.id)
                """, Long.class).setParameter("id", id).getResultList();
        return versions.isEmpty() ? null : versions.getFirst();
    }
}
