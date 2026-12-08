package com.stockflow.stockflow.account;

import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow.account.service.StaffEntitlementAccess;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/** 점원 관리 통합 테스트에서 DB 기준 이용권 fixture를 실제 서비스 대신 사용한다. */
@TestConfiguration(proxyBeanMethods = false)
public class StaffEntitlementFixture {
    @Bean
    @Primary
    StaffEntitlementAccess testStaffEntitlementAccess(JdbcTemplate jdbc) {
        return owner -> {
            long active = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM entitlement e WHERE e.owner_id=?
                    AND e.starts_at <= UTC_TIMESTAMP(6) AND e.expires_at > UTC_TIMESTAMP(6)
                    AND NOT EXISTS (SELECT 1 FROM refund r WHERE r.payment_id=e.payment_id AND r.status='SUCCEEDED')
                    """, Long.class, owner);
            if (active == 0) throw new BusinessException(ErrorCode.ENTITLEMENT_REQUIRED);
        };
    }
}
