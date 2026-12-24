package com.stockflow.stockflow.account;

import java.sql.Statement;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;

/** SQL로 만드는 테스트 점주가 활성 계정 행과 별도로 ID를 발급받도록 한다. */
public final class OwnerFixture {
    private OwnerFixture() {}

    public static long nextId(JdbcTemplate jdbc) {
        var keys = new GeneratedKeyHolder();
        jdbc.update(connection -> connection.prepareStatement(
                "INSERT INTO owner_identity (id) VALUES (DEFAULT)", Statement.RETURN_GENERATED_KEYS), keys);
        return Objects.requireNonNull(keys.getKey()).longValue();
    }
}
