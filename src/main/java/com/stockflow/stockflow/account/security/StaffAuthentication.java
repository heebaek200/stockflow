package com.stockflow.stockflow.account.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 캐시나 요청 트랜잭션의 과거 스냅샷을 사용하지 않고 점원의 최신 인증 버전을 읽는다. */
@Component
public class StaffAuthentication {
    private final JdbcTemplate jdbc;

    public StaffAuthentication(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** 삭제·부재 계정은 null이며 DB 장애는 호출자에게 전파해 인증을 닫는다. */
    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public Long currentVersion(long id) {
        var versions = jdbc.query("SELECT auth_version FROM staff WHERE id=? AND deleted_at IS NULL",
                (row, index) -> row.getLong(1), id);
        return versions.isEmpty() ? null : versions.getFirst();
    }
}
