package com.stockflow.stockflow.demo;


import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.account.dto.CurrentAccount;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.service.AccountService;
import com.stockflow.stockflow.inventory.dto.StockReceiptRequest;
import com.stockflow.stockflow.inventory.enums.MovementType;
import com.stockflow.stockflow.inventory.repository.StockBalanceRepository;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository;
import com.stockflow.stockflow.inventory.service.StockReceiptService;
import com.stockflow.stockflow.inventory.service.StoreUsageDayService;
import com.stockflow.stockflow.recommendation.dto.RecommendationRequest;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse;
import com.stockflow.stockflow.recommendation.enums.RecommendationDataSource;
import com.stockflow.stockflow.recommendation.service.RecommendationExecutionService;
import com.stockflow.stockflow.recommendation.service.RecommendationSettings;
import java.sql.ResultSet;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

/** 별도 로컬 컨테이너에만 연결해 실제 적재 트랜잭션과 로그인·추천을 함께 검증한다. */
@SpringBootTest(properties = {
        "spring.config.import=file:./scripts/demo-data/area-mappings.yaml",
        "spring.datasource.url=jdbc:mysql://127.0.0.1:${SEED_TEST_MYSQL_PORT}/stockflow_seed_88?allowPublicKeyRetrieval=true&useSSL=false",
        "spring.datasource.username=sf88",
        "spring.datasource.password=${SEED_TEST_MYSQL_PASSWORD}",
        "spring.data.redis.url=redis://127.0.0.1:${SEED_TEST_REDIS_PORT}"
})
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "SEED_TEST_MYSQL_PORT", matches = "[0-9]+")
class DemoSeedIntegrationTest {
    private static final LocalDate SEED_DAY = LocalDate.of(2027, 1, 30);
    private static final Instant SEED_TIME = SEED_DAY.atStartOfDay(ZoneId.of("Asia/Seoul")).toInstant();

    /** 적재 연결과 검증 연결 모두 같은 한국 업무일의 자정으로 고정한다. */
    @DynamicPropertySource
    static void databaseClock(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.hikari.connection-init-sql",
                () -> "SET SESSION timestamp = " + SEED_TIME.getEpochSecond());
    }

    /** 마감한 영업일이 다음 날부터 관측에 포함되는지 실제 대기 없이 검증한다. */
    static class SeedClock extends Clock {
        private final AtomicReference<Instant> now;
        private final ZoneId zone;

        SeedClock(AtomicReference<Instant> now, ZoneId zone) {
            this.now = now;
            this.zone = zone;
        }

        @Override public Instant instant() { return now.get(); }
        @Override public ZoneId getZone() { return zone; }
        @Override public Clock withZone(ZoneId zone) { return new SeedClock(now, zone); }
    }

    /** 이용권 판정과 추천 산정은 MySQL의 적재 시각부터 시작한다. */
    @TestConfiguration
    static class ClockConfiguration {
        @Bean
        @Primary
        SeedClock seedClock() {
            return new SeedClock(new AtomicReference<>(SEED_TIME), ZoneOffset.UTC);
        }
    }

    @Autowired SeedClock clock;
    @Autowired DataSource dataSource;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate transaction;
    @Autowired AccountService accounts;
    @Autowired StockBalanceRepository balances;
    @Autowired StockMovementRepository movements;
    @Autowired StockReceiptService receipts;
    @Autowired StoreUsageDayService usageDays;
    @Autowired RecommendationExecutionService recommendations;
    @Autowired RecommendationSettings settings;

    @ParameterizedTest
    @ValueSource(strings = {
            "SET @sf88_environment = 'ci', @sf88_database = 'wrong_database'",
            "SET @sf88_environment = 'prod', @sf88_database = DATABASE()",
            "SET @sf88_environment = NULL, @sf88_database = NULL",
            "SET @sf88_environment = 'ci', @sf88_database = DATABASE()"
    })
    void preservesUnrelatedProcedureEvenWhenItsNameMatches(String target) throws Exception {
        try (Connection db = dataSource.getConnection(); Statement sql = db.createStatement()) {
            sql.execute("CREATE PROCEDURE stockflow_seed_demo_88() SET @unrelated_called = 1");
            try {
                String original = procedureDefinition();
                assertThat(original).isNotBlank();
                sql.execute(target);
                assertThat(assertThrows(SQLException.class, () -> seed(sql)).getErrorCode()).isEqualTo(3819);
                assertThat(procedureDefinition()).isEqualTo(original);
            } finally {
                sql.execute("DROP PROCEDURE IF EXISTS stockflow_seed_demo_88");
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SET @sf88_environment = 'ci', @sf88_database = 'wrong_database'",
            "SET @sf88_environment = 'prod', @sf88_database = DATABASE()",
            "SET @sf88_environment = NULL, @sf88_database = NULL"
    })
    void rejectsInvalidTargetBeforeCreatingProcedure(String target) throws Exception {
        try (Connection db = dataSource.getConnection(); Statement sql = db.createStatement()) {
            sql.execute(target);
            try {
                assertThat(assertThrows(SQLException.class, () -> seed(sql)).getErrorCode()).isEqualTo(3819);
                assertThat(procedureDefinition()).isNull();
            } finally {
                sql.execute("DROP PROCEDURE IF EXISTS stockflow_seed_demo_88");
            }
        }
    }

    @Test
    void clientContinuingAfterErrorCannotCallOrDropExistingProcedure() throws Exception {
        try (Connection db = dataSource.getConnection(); Statement sql = db.createStatement()) {
            sql.execute("SET @sf88_environment = 'ci', @sf88_database = 'wrong_database', @unrelated_called = 0");
            sql.execute("CREATE PROCEDURE stockflow_seed_demo_88() SET @unrelated_called = 1");
            try {
                String original = procedureDefinition();
                List<String> rejected = new ArrayList<>();
                for (String statement : seedStatements()) {
                    try {
                        sql.execute(statement);
                    } catch (SQLException error) {
                        // Connector/J는 서버에 보내기 전에 읽기 전용 DDL을 거절할 수도 있다.
                        if (error.getErrorCode() == 3819) {
                            rejected.add("CHECK");
                        } else if (statement.startsWith("CREATE PROCEDURE") || statement.startsWith("DROP PROCEDURE")) {
                            rejected.add(statement.split(" ", 2)[0]);
                        } else {
                            throw error;
                        }
                    }
                }
                assertThat(rejected).containsExactly("CHECK", "DROP", "CREATE", "DROP");
                assertThat(procedureDefinition()).isEqualTo(original);
                try (ResultSet result = sql.executeQuery("SELECT @unrelated_called, @@SESSION.transaction_read_only")) {
                    assertThat(result.next()).isTrue();
                    assertThat(result.getInt(1)).isZero();
                    assertThat(result.getInt(2)).isZero();
                }
            } finally {
                sql.execute("SET SESSION transaction_read_only = FALSE");
                sql.execute("DROP PROCEDURE IF EXISTS stockflow_seed_demo_88");
            }
        }
    }

    private String procedureDefinition() {
        return jdbc.queryForObject("""
                SELECT MAX(routine_definition)
                  FROM information_schema.routines
                 WHERE routine_schema = DATABASE()
                   AND routine_type = 'PROCEDURE'
                   AND routine_name = 'stockflow_seed_demo_88'
                """, String.class);
    }

    @Test
    void rollbackThenSeedAndReplayWithoutTouchingManualChanges(@TempDir Path dir) throws Exception {
        DemoSeedInputs.write(dir, IntStream.rangeClosed(1, 7)
                .mapToObj(n -> "owner" + n + "@example.test").toList());
        List<String> logins = Files.readAllLines(dir.resolve("logins.tsv"));
        try (Connection db = dataSource.getConnection(); Statement sql = db.createStatement()) {
            sql.execute(Files.readString(dir.resolve("accounts.sql")).strip());
            sql.execute("SET @sf88_environment = 'ci', @sf88_database = DATABASE()");
            verifyRollback(sql);
            seed(sql);
            assertThat(procedureDefinition()).isNull();
            verifyInventory();
            verifyDailySupply();
            verifyMappings();
            verifyAccounts(logins);
            // 매장별 당일 추천 52건과 여울 정원점의 다음 날 입고 추천 1건.
            assertThat(number("SELECT COUNT(*) FROM recommendation_snapshot")).isEqualTo(53);

            // 담당자가 초기 데이터를 바꾸고 새 기록도 만든 상태에서 전체 파일을 다시 실행한다.
            sql.execute("UPDATE store SET name = '담당자 수정' WHERE id = 880005");
            sql.execute("""
                    INSERT INTO supplier (owner_id, name, created_at, updated_at)
                    VALUES (880001, '담당자 추가', UTC_TIMESTAMP(), UTC_TIMESTAMP())
                    """);
            long count = number("SELECT COUNT(*) FROM stock_movement");
            String initial = jdbc.queryForObject("SELECT MIN(created_at) FROM owner WHERE id > 880000", String.class);
            seed(sql);
            assertThat(number("SELECT COUNT(*) FROM stock_movement")).isEqualTo(count);
            assertThat(number("SELECT COUNT(*) FROM store WHERE name = '담당자 수정'")).isOne();
            assertThat(number("SELECT COUNT(*) FROM supplier WHERE name = '담당자 추가'")).isOne();
            assertThat(jdbc.queryForObject("SELECT MIN(created_at) FROM owner WHERE id > 880000", String.class))
                    .isEqualTo(initial);
            assertThat(number("SELECT COUNT(*) FROM owner")).isEqualTo(8);
            assertThat(number("SELECT COUNT(*) FROM store")).isEqualTo(13);
        }
        verifySourceTransitions(logins.getFirst().split("\t"));
    }

    private void seed(Statement sql) throws Exception {
        for (String statement : seedStatements()) {
            sql.execute(statement);
        }
    }

    /** MySQL 클라이언트의 DELIMITER 지시문만 분리하고 루틴 본문은 그대로 실행한다. */
    private List<String> seedStatements() throws Exception {
        String file = new ClassPathResource("db/data.sql").getContentAsString(StandardCharsets.UTF_8);
        String[] blocks = file.split("(?m)^DELIMITER [^\\r\\n]+");
        assertThat(blocks).hasSize(3);
        List<String> statements = new ArrayList<>();
        for (int i = 0; i < blocks.length; i++) {
            for (String statement : blocks[i].split(i == 1 ? "\\$\\$" : ";")) {
                if (!statement.isBlank()) {
                    statements.add(statement.strip());
                }
            }
        }
        return statements;
    }

    /** 마지막 결제 INSERT에서만 고유 키가 겹치도록 하여 앞서 쓴 재고까지 롤백되는지 확인한다. */
    private void verifyRollback(Statement sql) throws Exception {
        sql.execute("INSERT INTO owner_identity (id) VALUES (1)");
        sql.execute("""
                INSERT INTO owner (id, email, signup_method, password_hash, display_name, created_at, updated_at)
                VALUES (1, 'other@example.test', 'EMAIL', 'unused', '기존 점주', UTC_TIMESTAMP(), UTC_TIMESTAMP())
                """);
        sql.execute("""
                INSERT INTO payment (owner_id, provider_code, request_key, merchant_order_id, amount, status, requested_at)
                VALUES (1, 'KAKAOPAY', 'existing', 'sf88-v1-return', 9900, 'PENDING', UTC_TIMESTAMP())
                """);
        assertThat(assertThrows(SQLException.class, () -> seed(sql)).getErrorCode()).isEqualTo(1062);
        assertThat(number("SELECT COUNT(*) FROM owner")).isOne();
        assertThat(number("SELECT COUNT(*) FROM payment WHERE owner_id = 1")).isOne();
        assertThat(number("SELECT COUNT(*) FROM area_usage_reference")).isZero();
        assertThat(number("SELECT COUNT(*) FROM stock_movement")).isZero();
        sql.execute("UPDATE payment SET merchant_order_id = 'existing' WHERE owner_id = 1");
    }

    private void verifyInventory() {
        assertThat(number("SELECT COUNT(*) FROM owner WHERE id BETWEEN 880001 AND 880007")).isEqualTo(7);
        assertThat(number("SELECT COUNT(*) FROM store")).isEqualTo(13);
        assertThat(number("SELECT COUNT(*) FROM area_usage_reference")).isEqualTo(12);
        assertThat(number("SELECT COUNT(*) FROM staff")).isEqualTo(14);
        assertThat(number("SELECT COUNT(*) FROM item")).isEqualTo(125);
        assertThat(number("SELECT COUNT(*) FROM stock_balance")).isEqualTo(125);
        assertThat(number("SELECT COUNT(*) FROM email_delivery WHERE status = 'PENDING'")).isZero();
        assertThat(number("SELECT COUNT(DISTINCT type_code) FROM notification")).isEqualTo(3);
        assertThat(jdbc.queryForList("""
                SELECT p.owner_id
                  FROM refund r
                  JOIN payment p ON p.id = r.payment_id
                 WHERE r.status = 'SUCCEEDED'
                """, Long.class)).containsExactly(880007L);
        assertThat(number("SELECT COUNT(*) FROM entitlement WHERE expires_at < UTC_TIMESTAMP()")).isPositive();
        verifyLatestMovement();
        assertThat(number("""
                SELECT COUNT(*)
                  FROM (SELECT m.*
                             , LAG(quantity_after, 1, 0) OVER w AS prior_quantity
                             , ROW_NUMBER() OVER w AS expected_version
                          FROM stock_movement m
                        WINDOW w AS (PARTITION BY stock_balance_id ORDER BY balance_version)) v
                 WHERE quantity_before <> prior_quantity OR expected_version <> balance_version
                """)).isZero();
        assertThat(number("""
                SELECT COUNT(*)
                  FROM stocktake t
                  LEFT JOIN stock_movement m ON m.stocktake_id = t.id
                 WHERE m.id IS NULL OR t.counted_quantity <> m.quantity_after
                    OR t.expected_version + 1 <> m.balance_version
                """)).isZero();
        assertThat(jdbc.queryForList("""
                SELECT store_id
                  FROM store_usage_day
                 GROUP BY store_id
                HAVING COUNT(*) = 60
                 ORDER BY store_id
                """, Long.class)).containsExactly(880005L, 880007L, 880009L, 880011L, 880013L);
        assertThat(number("""
                SELECT COUNT(*)
                  FROM (SELECT store_id FROM store_usage_day
                         WHERE store_id IN (880002, 880003)
                         GROUP BY store_id
                        HAVING MIN(business_date) = DATE(UTC_TIMESTAMP() + INTERVAL 9 HOUR) - INTERVAL 3 YEAR
                           AND MAX(business_date) = DATE(UTC_TIMESTAMP() + INTERVAL 9 HOUR) - INTERVAL 1 DAY
                           AND COUNT(*) = DATEDIFF(MAX(business_date), MIN(business_date)) + 1) s
                """)).isEqualTo(2);
    }

    /** 현재고가 직전 원장의 수량·버전과 일치해도 마지막 변동을 놓쳤다면 불일치로 집계한다. */
    private void verifyLatestMovement() {
        String mismatches = """
                SELECT COUNT(*)
                  FROM stock_balance b
                  LEFT JOIN stock_movement m
                    ON m.stock_balance_id = b.id
                   AND m.balance_version = (
                       SELECT MAX(h.balance_version)
                         FROM stock_movement h
                        WHERE h.stock_balance_id = b.id
                   )
                 WHERE b.store_id BETWEEN 880001 AND 880013
                   AND (m.id IS NULL OR m.balance_version <> b.version OR m.quantity_after <> b.quantity)
                """;
        assertThat(number(mismatches)).isZero();
        transaction.executeWithoutResult(status -> {
            status.setRollbackOnly();
            assertThat(jdbc.update("""
                    UPDATE stock_balance b
                      JOIN stock_movement m ON m.stock_balance_id = b.id AND m.balance_version = b.version - 1
                       SET b.quantity = m.quantity_after
                         , b.version = m.balance_version
                     WHERE b.item_id = 881301
                    """)).isOne();
            assertThat(number(mismatches)).as("직전 변동으로 되돌린 현재고").isOne();
            assertThat(jdbc.update("UPDATE stock_balance SET quantity = quantity + 1 WHERE item_id = 881302")).isOne();
            assertThat(jdbc.update("UPDATE stock_balance SET version = version - 1 WHERE item_id = 881303")).isOne();
            assertThat(number(mismatches)).as("수량 또는 버전만 다른 두 품목 포함").isEqualTo(3);
        });
        assertThat(number(mismatches)).isZero();
    }

    /** 기존 매장 7곳에서 원두·우유·시럽의 전환 기간에 일별 수요를 나누고 분할 입고한 결과를 확인한다. */
    private void verifyDailySupply() {
        assertThat(number("""
                WITH daily AS (
                    SELECT b.store_id, i.name, m.business_date
                         , -SUM(IF(m.movement_type = 'CONSUMPTION_ISSUE', m.quantity_delta, 0)) AS used_units
                         , SUM(IF(m.movement_type = 'RECEIPT', m.quantity_delta, 0)) AS received_units
                      FROM stock_movement m
                      JOIN stock_balance b ON b.id = m.stock_balance_id
                      JOIN item i ON i.id = b.item_id
                     WHERE m.business_date >= DATE(UTC_TIMESTAMP() + INTERVAL 9 HOUR) - INTERVAL 7 DAY
                       AND m.movement_type IN ('CONSUMPTION_ISSUE', 'RECEIPT')
                     GROUP BY b.store_id, i.name, m.business_date
                )
                SELECT COUNT(*)
                  FROM daily a
                  JOIN daily n ON n.store_id = a.store_id AND n.business_date = a.business_date
                              AND n.name = CONCAT(a.name, '(신규 공급분)')
                 WHERE n.received_units = n.used_units
                   AND n.used_units > 0
                   AND a.used_units = (a.used_units + n.used_units) DIV 20
                """)).isEqualTo(7 * (7 + 6 + 7));
    }

    /** 자체 이력으로 추천되는 품목까지 포함해 외부 설정과 실제 상권 자료를 대조한다. */
    private void verifyMappings() {
        assertThat(settings.itemMappings()).hasSize(73);
        for (RecommendationSettings.ItemMapping mapping : settings.itemMappings()) {
            assertThat(jdbc.queryForObject("""
                    SELECT COUNT(*)
                      FROM store s
                      JOIN item i ON i.store_id = s.id
                      JOIN area_usage_reference r ON r.area_code = s.area_code
                          AND r.sales_band = s.sales_band AND r.size_band = s.size_band
                          AND r.base_unit = i.base_unit
                     WHERE s.id = ? AND i.id = ? AND r.id = ? AND r.item_key = ?
                    """, Long.class, mapping.storeId(), mapping.itemId(), mapping.referenceId(), mapping.itemKey()))
                    .as("item %s", mapping.itemId()).isOne();
        }
    }

    /** 로그인 파일의 행 순서와 매장 번호는 독립적이다. 각 점주와 두 점원의 실제 배정을 검증한다. */
    private void verifyAccounts(List<String> logins) {
        record Assignment(String ownerName, int firstStore, List<String> storeNames) {}
        List<Assignment> assignments = List.of(
                new Assignment("나루", 4, List.of("나루 골목점", "나루 본점")),
                new Assignment("여울", 6, List.of("여울 정원점", "여울 본점")),
                new Assignment("노을", 8, List.of("노을 테라스점", "노을 본점")),
                new Assignment("오후", 10, List.of("오후 산책점", "오후 본점")),
                new Assignment("모래", 12, List.of("모래 공방점", "모래 본점")),
                new Assignment("새봄", 1, List.of("전포 새봄점")),
                new Assignment("전포", 2, List.of("전포 로스터리", "전포 베이커리")));
        assertThat(logins).hasSize(assignments.size());
        for (int n = 1; n <= assignments.size(); n++) {
            Assignment expected = assignments.get(n - 1);
            String[] row = logins.get(n - 1).split("\t");
            assertThat(row[0]).isEqualTo("owner" + n + "@example.test");
            assertThat(row[2]).isEqualTo("sf88view" + n);
            assertThat(row[4]).isEqualTo("sf88receipt" + n);
            AccountPrincipal owner = accounts.loginOwner(row[0], row[1]).principal();
            CurrentAccount context = accounts.current(owner);
            assertThat(context.accountId()).isEqualTo(880000L + n);
            assertThat(context.displayName()).isEqualTo(expected.ownerName());
            assertThat(context.entitlementActive()).isTrue();
            assertThat(context.ownerContext().onboardingComplete()).isTrue();
            assertThat(jdbc.queryForList("SELECT name FROM store WHERE owner_id = ? ORDER BY id",
                    String.class, context.accountId())).containsExactlyElementsOf(expected.storeNames());
            int firstStore = expected.firstStore();
            long firstId = 880000L + firstStore;
            boolean hasSecondStore = expected.storeNames().size() == 2;
            assertThat(context.ownerContext().activeStoreIds())
                    .isEqualTo(hasSecondStore ? List.of(firstId, firstId + 1) : List.of(firstId));
            long staffStore = n <= 5 ? firstId + 1 : firstId;
            CurrentAccount.StaffContext viewer = accounts.current(accounts.loginStaff(row[2], row[3]).principal()).staffContext();
            assertThat(viewer.storeId()).isEqualTo(staffStore);
            assertThat(viewer.canViewDashboard()).isTrue();
            assertThat(viewer.canCorrectReceipt()).isFalse();
            CurrentAccount.StaffContext corrector = accounts.current(accounts.loginStaff(row[4], row[5]).principal()).staffContext();
            assertThat(corrector.storeId()).isEqualTo(staffStore);
            assertThat(corrector.canViewDashboard()).isFalse();
            assertThat(corrector.canCorrectReceipt()).isTrue();
            if (n == 7) {
                verifyHistory(owner, firstStore);
            } else {
                verifyNewStore(owner, firstStore);
            }
            if (hasSecondStore) {
                verifyHistory(owner, firstStore + 1);
            }
        }
    }

    /** 여울 정원점은 상권 일평균이 원두 3,304.8g, 컵 119.3개인 중형 매장이다. */
    private void verifyNewStore(AccountPrincipal owner, int store) {
        RecommendationResponse beans = recommend(owner, store, 1, RecommendationDataSource.AREA_REFERENCE);
        recommend(owner, store, 2, RecommendationDataSource.AREA_REFERENCE);
        recommend(owner, store, 3, RecommendationDataSource.AREA_REFERENCE);
        RecommendationResponse cups = recommend(owner, store, 4, RecommendationDataSource.AREA_REFERENCE);
        recommend(owner, store, 5, RecommendationDataSource.NONE);
        if (store != 6) {
            return;
        }

        // 원두는 7일 수요와 일평균의 40%를 확보하고 마지막에만 100g 단위로 올린다.
        assertThat(beans.calculation().currentStock()).isEqualTo(3305);
        assertThat(beans.calculation().settings().orderMultiple()).isEqualTo(100);
        assertOrder(beans, "23133.6", "3305", "1321.92", "21150.52", 21200);

        RecommendationResponse tomorrow = recommendations.recommend(owner, 880000L + store,
                new RecommendationRequest(beans.itemId(), SEED_DAY.plusDays(1)));
        assertThat(tomorrow.sourceType()).isEqualTo(RecommendationDataSource.AREA_REFERENCE);
        assertThat(BigDecimal.valueOf(tomorrow.calculation().currentStock())
                .subtract(tomorrow.calculation().expectedAvailableStock())).isEqualByComparingTo("3304.8");
        assertOrder(tomorrow, "23133.6", "0.2", "1321.92", "24455.32", 24500);

        // 컵은 14일 수요와 납품 소요량 2일분의 75%를 합쳐도 현재고보다 적다.
        assertOrder(cups, "1670.2", "1904", "178.95", "0", 0);
    }

    private void verifyHistory(AccountPrincipal owner, int store) {
        RecommendationResponse beans = recommend(owner, store, 1, RecommendationDataSource.STORE_HISTORY);
        if (store == 7) {
            verifyHistoryOrder(880000L + store, beans);
        }
        RecommendationResponse nine = recommend(owner, store, 9, RecommendationDataSource.AREA_REFERENCE);
        assertThat(nine.calculation().receiptCount()).isEqualTo(9);
        assertThat(nine.calculation().observedDays()).isEqualTo(7);
        RecommendationResponse six = recommend(owner, store, 10, RecommendationDataSource.AREA_REFERENCE);
        assertThat(six.calculation().receiptCount()).isEqualTo(10);
        assertThat(six.calculation().observedDays()).isEqualTo(6);
        RecommendationResponse seven = recommend(owner, store, 11, RecommendationDataSource.STORE_HISTORY);
        assertThat(seven.calculation().receiptCount()).isEqualTo(10);
        assertThat(seven.calculation().observedDays()).isEqualTo(7);
    }

    /** 여울 본점의 1월 2~29일에는 공휴일 없이 각 요일이 네 번씩 있어 7일 수요는 관측 합계의 1/4이다. */
    private void verifyHistoryOrder(long storeId, RecommendationResponse beans) {
        StockBalance balance = balances.findByStore_IdAndItem_Id(storeId, beans.itemId()).orElseThrow();
        List<StockMovementRepository.DailyConsumption> days = movements.findRecommendationConsumption(balance.getId(), balance.getVersion(),
                MovementType.CONSUMPTION_ISSUE, SEED_DAY.minusDays(28), SEED_DAY);
        assertThat(days).hasSize(28);
        BigDecimal total = days.stream().map(StockMovementRepository.DailyConsumption::getQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(total).isEqualByComparingTo("127915");
        assertThat(total.divide(BigDecimal.valueOf(days.size()), 4, RoundingMode.HALF_UP))
                .isEqualByComparingTo("4568.3929");
        // 마지막 7일 중 신규 공급분으로 옮긴 수량까지 합치면 기존 28일 총소모량이 유지된다.
        assertThat(number("""
                SELECT -SUM(m.quantity_delta)
                  FROM stock_movement m
                  JOIN stock_balance b ON b.id = m.stock_balance_id
                 WHERE b.store_id = 880007 AND b.item_id IN (880701, 880709)
                   AND m.movement_type = 'CONSUMPTION_ISSUE'
                   AND m.business_date BETWEEN '2027-01-02' AND '2027-01-29'
                """)).isEqualTo(167762);
        assertThat(beans.calculation().observedDays()).isEqualTo(28);
        assertThat(beans.calculation().currentStock()).isEqualTo(5948);
        assertOrder(beans, "31978.75", "5948", "1827.3571", "27858.1071", 27900);
    }

    /** 응답의 중간값과 발주 단위 적용 전후 수량을 추천 구현과 독립적으로 산정한 값에 대조한다. */
    private void assertOrder(RecommendationResponse result, String coverage, String available,
                             String safety, String additional, long quantity) {
        assertThat(result.calculatedAt().toInstant()).isEqualTo(clock.instant());
        RecommendationResponse.Calculation calculation = result.calculation();
        assertThat(calculation.expectedCoverageConsumption()).isEqualByComparingTo(coverage);
        assertThat(calculation.expectedAvailableStock()).isEqualByComparingTo(available);
        assertThat(calculation.safetyStock()).isEqualByComparingTo(safety);
        assertThat(calculation.expectedCoverageConsumption().add(calculation.safetyStock())
                .subtract(calculation.expectedAvailableStock()).max(BigDecimal.ZERO))
                .isEqualByComparingTo(additional);
        assertThat(result.recommendedQuantity()).isEqualTo(quantity);
    }

    /** 나루 본점에서 실제 입고·마감 서비스를 거쳐 기존 추천을 재조회하지 않고 매번 새로 산정한다. */
    private void verifySourceTransitions(String[] login) {
        AccountPrincipal owner = accounts.loginOwner(login[0], login[1]).principal();
        RecommendationResponse beans = recommend(owner, 5, 9, RecommendationDataSource.AREA_REFERENCE);
        assertOrder(beans, "23133.6", "6609", "1321.92", "17846.52", 17900);
        receipts.create(owner, 880005L, UUID.randomUUID().toString(),
                new StockReceiptRequest.Create(SEED_TIME, List.of(new StockReceiptRequest.Line(0, beans.itemId(), 100))));
        RecommendationResponse tenth = recommend(owner, 5, 9, RecommendationDataSource.STORE_HISTORY);
        assertThat(tenth.calculation().receiptCount()).isEqualTo(10);
        assertThat(tenth.calculation().observedDays()).isEqualTo(7);
        assertThat(tenth.calculation().currentStock()).isEqualTo(6709);
        assertThat(tenth.recommendedQuantity()).isEqualTo(17000L);

        RecommendationResponse syrup = recommend(owner, 5, 11, RecommendationDataSource.STORE_HISTORY);
        assertOrder(syrup, "6222", "927", "666.6429", "5961.6429", 6000);

        // 우유 소비가 없는 당일은 마감해도 관측 대상이 아니다. 다음 날부터 마감 여부가 표본을 바꾼다.
        usageDays.save(owner, 880005L, SEED_DAY, true);
        verifySixDayMilk(owner);
        usageDays.save(owner, 880005L, SEED_DAY, false);
        clock.now.set(SEED_TIME.plus(1, ChronoUnit.DAYS));
        try {
            AccountPrincipal nextDayOwner = accounts.loginOwner(login[0], login[1]).principal();
            verifySixDayMilk(nextDayOwner);
            usageDays.save(nextDayOwner, 880005L, SEED_DAY, true);
            RecommendationResponse seventh = recommend(nextDayOwner, 5, 10, RecommendationDataSource.STORE_HISTORY);
            assertThat(seventh.calculation().receiptCount()).isEqualTo(10);
            assertThat(seventh.calculation().observedDays()).isEqualTo(7);
            assertOrder(seventh, "36506.5714", "30239", "3042.2143", "9309.7857", 9400);
            usageDays.save(nextDayOwner, 880005L, SEED_DAY, false);
            verifySixDayMilk(nextDayOwner);
        } finally {
            clock.now.set(SEED_TIME);
        }
    }

    /** 미마감·무소비일을 제외하면 여섯 날만 남아 흰 우유의 상권 참고량을 쓴다. */
    private void verifySixDayMilk(AccountPrincipal owner) {
        RecommendationResponse milk = recommend(owner, 5, 10, RecommendationDataSource.AREA_REFERENCE);
        assertThat(milk.calculation().receiptCount()).isEqualTo(10);
        assertThat(milk.calculation().observedDays()).isEqualTo(6);
        assertOrder(milk, "45360", "30239", "3780", "18901", 19000);
    }

    private RecommendationResponse recommend(AccountPrincipal owner, int store, int code,
                                              RecommendationDataSource expected) {
        long item = 880000L + store * 100L + code;
        RecommendationRequest request = new RecommendationRequest(item, LocalDate.now(clock.withZone(ZoneId.of("Asia/Seoul"))));
        RecommendationResponse result = recommendations.recommend(owner, 880000L + store, request);
        assertThat(result.sourceType()).as("item %s", item).isEqualTo(expected);
        if (expected == RecommendationDataSource.NONE) {
            assertThat(result.recommendedQuantity()).isNull();
            assertThat(result.id()).isNull();
        } else {
            assertThat(result.recommendedQuantity()).isNotNull();
            assertThat(result.explanation()).isNotBlank();
        }
        return result;
    }

    private long number(String query) {
        return jdbc.queryForObject(query, Long.class);
    }
}
