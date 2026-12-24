package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.account.OwnerFixture;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.security.AccessTokens;
import com.stockflow.stockflow.account.security.LoginSessions;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.test.context.transaction.BeforeTransaction;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/** 추천 산정과 과거 이력 조회에 동일한 한국 업무일, 권한 및 DB 데이터를 제공한다. */
@SpringBootTest(properties = "stockflow.ai.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
@Transactional
@org.springframework.context.annotation.Import(RecommendationIntegrationSupport.ClockConfiguration.class)
abstract class RecommendationIntegrationSupport {
    static final LocalDate TODAY = LocalDate.of(2026, 12, 14);

    /** UTC는 아직 전날인 한국 자정에 고정해 실행 날짜에 따라 테스트가 달라지지 않게 한다. */
    @TestConfiguration
    static class ClockConfiguration {
        // 실제 외부 호출만 대체하고 프롬프트 구성과 응답 검증은 운영 코드를 사용한다.
        @Bean
        ChatClient recommendationChatClient(ChatModel model) {
            // Spring AI의 기본 옵션 처리는 유지하고 모델의 call만 모의 객체에 위임한다.
            return ChatClient.create(model::call);
        }

        @Bean
        @Primary
        Clock recommendationClock() {
            return Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.ofHours(9)), ZoneOffset.UTC);
        }
    }
    @MockitoBean ChatModel model;
    @Autowired ObjectMapper mapper;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    @Autowired RecommendationExecutionService execution;
    @Autowired Clock clock;
    @Autowired MockMvc mvc;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired EntityManager entityManager;
    long ownerId;
    long storeId;
    long otherStoreId;

    /** 인가 서비스가 별도 트랜잭션에서 읽는 점포와 이용권만 먼저 커밋한다. */
    @BeforeTransaction
    void prepareScope() {
        String key = UUID.randomUUID().toString();
        String email = key + "@example.test";
        jdbc.update("""
                INSERT INTO owner(id, email,signup_method,password_hash,display_name,created_at,updated_at)
                VALUES (?, ?,'EMAIL','unused','추천 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """, OwnerFixture.nextId(jdbc), email);
        ownerId = jdbc.queryForObject("SELECT id FROM owner WHERE email=?", Long.class, email);
        storeId = createStore(key);
        otherStoreId = createStore(key + "-2");
        jdbc.update("""
                INSERT INTO payment(owner_id,provider_code,request_key,merchant_order_id,amount,status,requested_at,approved_at)
                VALUES (?,'KAKAOPAY',?,?,9900,'APPROVED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """, ownerId, key, key);
        jdbc.update("""
                INSERT INTO entitlement(owner_id,payment_id,acquired_at,starts_at,expires_at)
                SELECT owner_id,id,?,?,?
                FROM payment WHERE owner_id=?
                """, TODAY.minusDays(2).atStartOfDay(), TODAY.minusDays(2).atStartOfDay(),
                TODAY.plusDays(1).atStartOfDay(), ownerId);
    }

    /** 품목과 현재고는 테스트 롤백으로 제거하고 별도로 커밋한 데이터만 정리한다. */
    @AfterTransaction
    void removeScope() {
        jdbc.update("DELETE FROM staff_assignment WHERE store_id=?", storeId);
        jdbc.update("DELETE FROM staff WHERE owner_id=?", ownerId);
        jdbc.update("DELETE FROM entitlement WHERE owner_id=?", ownerId);
        jdbc.update("DELETE FROM payment WHERE owner_id=?", ownerId);
        jdbc.update("DELETE FROM store WHERE owner_id=?", ownerId);
        jdbc.update("DELETE FROM owner WHERE id=?", ownerId);
    }

    /** 어제까지 7일 동안 총 35개를 판매하고 오늘 판매 후 현재고를 17개로 맞춘다. */
    long prepareFivePerDay(int soldToday) {
        // 실제 DB 실행 날짜와 관계없이 고정된 한국 업무일에 마감 가능한 점포를 준비한다.
        jdbc.update("UPDATE store SET created_at=? WHERE id=?", TODAY.minusDays(30).atStartOfDay(), storeId);
        long itemId = createItem(storeId);
        prepareStoreHistory(itemId);
        jdbc.update("UPDATE stock_balance SET quantity=17, version=2 WHERE item_id=?", itemId);
        jdbc.update("""
                INSERT INTO stock_movement(stock_balance_id,balance_version,movement_type,quantity_before,
                    quantity_delta,quantity_after,business_date,occurred_at,actor_type,actor_owner_id)
                SELECT id,1,'SALE',?,-35,?, ?,?,'OWNER',? FROM stock_balance WHERE item_id=?
                UNION ALL
                SELECT id,2,'SALE',?,?,17,?,?,'OWNER',? FROM stock_balance WHERE item_id=?
                """, 52 + soldToday, 17 + soldToday, TODAY.minusDays(1), TODAY.minusDays(1).atTime(3, 0),
                ownerId, itemId, 17 + soldToday, -soldToday, TODAY, TODAY.minusDays(1).atTime(15, 0),
                ownerId, itemId);
        jdbc.update("""
                INSERT INTO item_reorder_setting(item_id,lookback_days,coverage_days,forecast_basis,
                    safety_stock_basis,safety_stock_rate,minimum_order_quantity,order_multiple,created_at,updated_at)
                VALUES (?,28,3,'DAILY_AVERAGE','DAILY_CONSUMPTION_PERCENT',0.4,1,12,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """, itemId);
        return itemId;
    }

    /** 다른 근거가 부족해 결과가 NONE이 되는 경우를 배제하기 위해 두 경계를 모두 충족시킨다. */
    void prepareStoreHistory(long itemId) {
        prepareStoreHistory(storeId, itemId);
    }

    void prepareStoreHistory(long targetStore, long itemId) {
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.ofHours(9)));
        jdbc.update("UPDATE item SET created_at=? WHERE id=?", today.minusDays(20).atStartOfDay(), itemId);
        for (int day = 1; day <= 7; day++) {
            jdbc.update("""
                    INSERT INTO store_usage_day(store_id,business_date,closed_at,created_at,updated_at)
                    VALUES (?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                    """, targetStore, today.minusDays(day));
        }
        for (int day = 1; day <= 10; day++) {
            jdbc.update("""
                    INSERT INTO stock_receipt(store_id,received_at,actor_type,actor_owner_id)
                    VALUES (?,?,'OWNER',?)
                    """, targetStore, today.minusDays(day).atStartOfDay(), ownerId);
        }
        jdbc.update("""
                INSERT INTO stock_receipt_line(stock_receipt_id,item_id,quantity)
                SELECT id,?,1 FROM stock_receipt WHERE store_id=?
                """, itemId, targetStore);
    }

    /** 조회와 산정 권한 테스트에 사용할 배정된 점원 계정을 만든다. */
    long createAssignedStaff() {
        String login = UUID.randomUUID().toString();
        // 인증 필터가 별도 트랜잭션에서 점원 계정과 배정을 조회할 수 있게 한다.
        TransactionTemplate setup = new TransactionTemplate(transactions);
        setup.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return setup.execute(status -> {
            jdbc.update("""
                    INSERT INTO staff(owner_id,login_id,password_hash,display_name,created_at,updated_at)
                    VALUES (?,?,'unused','추천 점원',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                    """, ownerId, login);
            long id = jdbc.queryForObject("SELECT id FROM staff WHERE login_id=?", Long.class, login);
            jdbc.update("""
                    INSERT INTO staff_assignment(staff_id,store_id,can_view_dashboard,can_correct_receipt,created_at,updated_at)
                    VALUES (?,?,true,true,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                    """, id, storeId);
            return id;
        });
    }

    void expireEntitlement() {
        // 실제 권한 검사가 만료 상태를 볼 수 있도록 별도 트랜잭션에서 확정한다.
        TransactionTemplate expiry = new TransactionTemplate(transactions);
        expiry.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        expiry.executeWithoutResult(status -> jdbc.update(
                "UPDATE entitlement SET expires_at=? WHERE owner_id=?",
                LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).minusSeconds(1), ownerId));
    }

    AccountPrincipal owner() {
        return new AccountPrincipal(ownerId, AccountRole.OWNER, "test");
    }

    long createStore(String name) {
        jdbc.update("INSERT INTO store(owner_id,name,created_at,updated_at) VALUES (?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",
                ownerId, name);
        return jdbc.queryForObject("SELECT id FROM store WHERE owner_id=? AND name=?", Long.class, ownerId, name);
    }

    long createItem(long targetStore) {
        return createItem(targetStore, "추천 품목");
    }

    /** 같은 점포에서 품목 필터를 검증할 수 있도록 품목명을 구분한다. */
    long createItem(long targetStore, String name) {
        jdbc.update("""
                INSERT INTO item(store_id,name,base_unit,item_kind,created_at,updated_at)
                VALUES (?,?,'EA','RETAIL','2026-11-01 00:00:00','2026-11-01 00:00:00')
                """, targetStore, name);
        long itemId = jdbc.queryForObject("SELECT id FROM item WHERE store_id=? AND name=?", Long.class, targetStore, name);
        jdbc.update("""
                INSERT INTO stock_balance(store_id,item_id,quantity,version,created_at,updated_at)
                VALUES (?,?,5,1,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """, targetStore, itemId);
        return itemId;
    }
}
