package com.stockflow.stockflow.account.security;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 요청 트랜잭션의 이전 스냅샷과 분리해 커밋된 계정 식별자와 인증 버전을 읽는다. */
@Component
public class AccountAuthentication {
    private final EntityManager entities;

    public AccountAuthentication(EntityManager entities) { this.entities = entities; }

    /** 점주는 버전 없이 계정 UUID만 비교한다. */
    public record Identity(String uuid, long version) {}

    /** 삭제·부재 계정은 null을 반환하고 DB 장애는 호출자에게 전파한다. */
    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public Identity current(long id, AccountRole role) {
        String query = switch (role) {
            case OWNER -> "SELECT o.accountUuid, 0L FROM Owner o WHERE o.id = :id";
            case STAFF -> "SELECT s.accountUuid, s.authVersion FROM Staff s WHERE s.id = :id AND s.deletedAt IS NULL";
        };
        return entities.createQuery(query, Identity.class).setParameter("id", id).getSingleResultOrNull();
    }
}
