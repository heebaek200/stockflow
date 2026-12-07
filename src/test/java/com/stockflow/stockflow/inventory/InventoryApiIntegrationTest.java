package com.stockflow.stockflow.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.security.AccessTokens;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.inventory.entity.StockMovement;
import com.stockflow.stockflow.inventory.enums.MovementType;
import com.stockflow.stockflow.inventory.service.StockChangeService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class InventoryApiIntegrationTest {
    private static final String ITEM_JSON = """
            {"name":"원두","baseUnit":"G","itemKind":"INGREDIENT","shortageThreshold":10,"overstockThreshold":30}
            """;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired StockChangeService changes;
    @Autowired TransactionTemplate transaction;

    private final List<Long> owners = new ArrayList<>();
    private final List<LoginSessions.Login> logins = new ArrayList<>();

    /** 품목 등록과 현재고 행을 함께 검증하고 DB의 활성 이름 고유 제약을 확인한다. */
    @Test
    void createsZeroBalanceAndRejectsDuplicateActiveNamesWithinTheSameStore() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        assertThat(balanceValue(item, "quantity")).isZero();
        assertThat(balanceValue(item, "version")).isZero();
        assertThat(stepCount(fixture.storeId(), "ITEM_SETUP")).isEqualTo(1);

        postItem(fixture, ITEM_JSON.replace("원두", " 원두 "))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
        mvc.perform(get(items(fixture)).param("page", Long.toString(Long.MAX_VALUE)).param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isEmpty())
                .andExpect(jsonPath("$.data.totalElements").value(1));
        createItem(createStore(fixture.login()));
    }

    /** 실제 목록 쿼리가 점포 범위, ID 정렬과 두 번째 페이지의 오프셋을 적용하는지 확인한다. */
    @Test
    void pagesActiveItemsWithMySqlLimitAndOffset() throws Exception {
        StoreFixture fixture = createStore();
        long first = createItem(fixture);
        postItem(fixture, ITEM_JSON.replace("원두", "우유")).andExpect(status().isCreated());
        createItem(createStore(fixture.login()));

        // size=1이면 두 번째 요청에서 실제 목록 쿼리에 0이 아닌 OFFSET이 전달된다.
        mvc.perform(get(items(fixture)).param("page", "0").param("size", "1")
                        .header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].name").value("우유"))
                .andExpect(jsonPath("$.data.totalElements").value(2));
        mvc.perform(get(items(fixture)).param("page", "1").param("size", "1")
                        .header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(is(first), Long.class))
                .andExpect(jsonPath("$.data.totalElements").value(2));
    }

    /** 두 요청이 동시에 0을 초기화해도 수량 0의 변동과 새 버전이 한 번만 기록되는지 확인한다. */
    @Test
    void recordsZeroInitialStockOnlyOnceUnderConcurrentAndRepeatedRequests() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
            Future<Integer> first = workers.submit(() -> startInitialStock(fixture, item, ready, start));
            Future<Integer> second = workers.submit(() -> startInitialStock(fixture, item, ready, start));
            // 두 요청을 준비시킨 뒤 함께 출발시켜 서로 다른 트랜잭션에서 경쟁하게 한다.
            boolean bothReady = ready.await(10, TimeUnit.SECONDS);
            start.countDown();
            assertThat(bothReady).isTrue();
            assertThat(List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 409);
        }
        initialStock(fixture, item, 0).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INITIAL_STOCK_ALREADY_STARTED"));

        assertThat(balanceValue(item, "quantity")).isZero();
        assertThat(balanceValue(item, "version")).isEqualTo(1);
        assertThat(movementCount(item)).isEqualTo(1);
        assertThat(stepCount(fixture.storeId(), "INITIAL_STOCK")).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM stock_movement m JOIN stock_balance b ON b.id = m.stock_balance_id
                WHERE b.item_id = ? AND m.movement_type = 'INITIAL_STOCK' AND m.balance_version = 1
                  AND m.quantity_before = 0 AND m.quantity_delta = 0 AND m.quantity_after = 0
                  AND m.actor_type = 'OWNER' AND m.actor_owner_id = ? AND m.actor_staff_id IS NULL
                """, Long.class, item, fixture.login().principal().accountId())).isEqualTo(1);
    }

    /** 이력이 생긴 품목은 단위를 잠그고 논리 삭제 뒤에도 과거 변동을 보존한다. */
    @Test
    void locksTheBaseUnitAndKeepsHistoryAfterSoftDelete() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        initialStock(fixture, item, 7).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.stock.quantity").value(7))
                .andExpect(jsonPath("$.data.stock.version").value(1));
        mvc.perform(put(items(fixture) + "/{id}", item).header(HttpHeaders.AUTHORIZATION, fixture.authorization())
                        .contentType(MediaType.APPLICATION_JSON).content(ITEM_JSON.replace("\"G\"", "\"EA\"")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ITEM_UNIT_LOCKED"));
        mvc.perform(put(items(fixture) + "/{id}", item).header(HttpHeaders.AUTHORIZATION, fixture.authorization())
                        .contentType(MediaType.APPLICATION_JSON).content(ITEM_JSON.replace("30", "40")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.overstockThreshold").value(40));

        mvc.perform(delete(items(fixture) + "/{id}", item)
                        .header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        grantEntitlement(fixture.login().principal().accountId());
        mvc.perform(delete(items(fixture) + "/{id}", item)
                        .header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isNoContent());
        mvc.perform(get(items(fixture)).header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isEmpty());
        mvc.perform(get(items(fixture) + "/{id}/stock/movements", item).param("afterVersion", "0")
                        .header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].type").value("INITIAL_STOCK"));
        mvc.perform(get(items(fixture) + "/{id}/stock/movements", item).param("afterVersion", "2")
                        .header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        createItem(fixture);
    }

    /** JWT가 유효해도 점포 범위를 벗어난 요청과 점원의 재고 쓰기를 거부한다. */
    @Test
    void enforcesOwnershipStaffAssignmentAndActiveEntitlement() throws Exception {
        StoreFixture fixture = createStore();
        StoreFixture foreign = createStore();
        long item = createItem(fixture);
        String stock = items(fixture) + "/{id}/stock";
        mvc.perform(get(stock, item).header(HttpHeaders.AUTHORIZATION, foreign.authorization()))
                .andExpect(status().isNotFound());
        mvc.perform(get(items(foreign) + "/{id}/stock", item)
                        .header(HttpHeaders.AUTHORIZATION, foreign.authorization()))
                .andExpect(status().isNotFound());
        mvc.perform(post(items(foreign) + "/{id}/initial-stock", item)
                        .header(HttpHeaders.AUTHORIZATION, foreign.authorization())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":4}"))
                .andExpect(status().isNotFound());

        long ownerId = fixture.login().principal().accountId();
        long staffId = createStaff(ownerId, fixture.storeId());
        String staff = authorization(startLogin(staffId, AccountRole.STAFF));
        mvc.perform(get(stock, item).header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        grantEntitlement(ownerId);
        mvc.perform(get(stock, item).header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.itemId").value(is(item), Long.class));
        mvc.perform(get(items(foreign)).header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isNotFound());
        mvc.perform(post(items(fixture) + "/{id}/initial-stock", item).header(HttpHeaders.AUTHORIZATION, staff)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":4}"))
                .andExpect(status().isForbidden());
        assertThat(movementCount(item)).isZero();
    }

    /** JSON 소수의 정수 변환과 잘못된 경고 기준의 저장을 방지한다. */
    @Test
    void rejectsNonIntegralQuantitiesAndReversedThresholds() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        postItem(fixture, ITEM_JSON.replace("30", "1.5"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        postItem(fixture, ITEM_JSON.replace("30", "5"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post(items(fixture) + "/{id}/initial-stock", item)
                        .header(HttpHeaders.AUTHORIZATION, fixture.authorization())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":1.5}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        assertThat(movementCount(item)).isZero();
    }

    /** 음수 재고와 후속 업무 실패가 현재고·버전·변동 이력을 부분 반영하지 않는지 확인한다. */
    @Test
    void rollsBackBalanceAndMovementWhenAStockChangeCannotCommit() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        initialStock(fixture, item, 4).andExpect(status().isCreated());

        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> applyDelta(fixture, item, -5)))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.code()).isEqualTo(ErrorCode.INSUFFICIENT_STOCK));
        assertThat(balanceValue(item, "quantity")).isEqualTo(4);
        assertThat(movementCount(item)).isEqualTo(1);

        // 공통 서비스는 호출 업무의 트랜잭션에 참여하므로 이후 업무가 실패하면 함께 롤백된다.
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            applyDelta(fixture, item, -2);
            throw new IllegalStateException("후속 저장 실패");
        })).isInstanceOf(IllegalStateException.class).hasMessage("후속 저장 실패");
        assertThat(balanceValue(item, "quantity")).isEqualTo(4);
        assertThat(balanceValue(item, "version")).isEqualTo(1);
        assertThat(movementCount(item)).isEqualTo(1);
    }

    /** 테스트에서 추가한 데이터와 Redis 로그인만 정리한다. */
    @AfterEach
    void removeFixtures() {
        for (LoginSessions.Login login : logins) {
            sessions.revoke(login.principal());
        }
        for (long owner : owners) {
            jdbc.update("""
                    DELETE m FROM stock_movement m JOIN stock_balance b ON b.id = m.stock_balance_id
                    JOIN store s ON s.id = b.store_id WHERE s.owner_id = ?
                    """, owner);
            jdbc.update("DELETE FROM stock_balance WHERE store_id IN (SELECT id FROM store WHERE owner_id = ?)", owner);
            jdbc.update("DELETE FROM item WHERE store_id IN (SELECT id FROM store WHERE owner_id = ?)", owner);
            jdbc.update("DELETE FROM store_onboarding_step WHERE store_id IN (SELECT id FROM store WHERE owner_id = ?)", owner);
            jdbc.update("DELETE FROM staff_assignment WHERE staff_id IN (SELECT id FROM staff WHERE owner_id = ?)", owner);
            jdbc.update("DELETE FROM staff WHERE owner_id = ?", owner);
            jdbc.update("DELETE FROM entitlement WHERE owner_id = ?", owner);
            jdbc.update("DELETE FROM payment WHERE owner_id = ?", owner);
            jdbc.update("DELETE FROM store WHERE owner_id = ?", owner);
            jdbc.update("DELETE FROM owner WHERE id = ?", owner);
        }
    }

    private int startInitialStock(StoreFixture fixture, long item, CountDownLatch ready, CountDownLatch start)
            throws Exception {
        ready.countDown();
        if (!start.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("동시 초기화 시작 신호가 도착하지 않았습니다.");
        }
        return initialStock(fixture, item, 0).andReturn().getResponse().getStatus();
    }

    private void applyDelta(StoreFixture fixture, long item, long delta) {
        changes.apply(fixture.login().principal(), fixture.storeId(), item, MovementType.OTHER_ISSUE, delta,
                Instant.now(), StockMovement.Source.none());
    }

    private ResultActions initialStock(StoreFixture fixture, long item, int quantity) throws Exception {
        return mvc.perform(post(items(fixture) + "/{id}/initial-stock", item)
                .header(HttpHeaders.AUTHORIZATION, fixture.authorization())
                .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":" + quantity + "}"));
    }

    private ResultActions postItem(StoreFixture fixture, String body) throws Exception {
        return mvc.perform(post(items(fixture)).header(HttpHeaders.AUTHORIZATION, fixture.authorization())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long createItem(StoreFixture fixture) throws Exception {
        byte[] body = postItem(fixture, ITEM_JSON).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsByteArray();
        return json.readTree(body).get("data").get("id").asLong();
    }

    private StoreFixture createStore() {
        String email = UUID.randomUUID() + "@example.test";
        jdbc.update("""
                INSERT INTO owner (email, signup_method, password_hash, display_name, created_at, updated_at)
                VALUES (?, 'EMAIL', 'test-hash', '재고 테스트 점주', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, email);
        long ownerId = jdbc.queryForObject("SELECT id FROM owner WHERE email = ?", Long.class, email);
        owners.add(ownerId);
        return createStore(startLogin(ownerId, AccountRole.OWNER));
    }

    private StoreFixture createStore(LoginSessions.Login login) {
        long owner = login.principal().accountId();
        String name = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO store (owner_id, name, created_at, updated_at) VALUES (?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))",
                owner, name);
        long store = jdbc.queryForObject("SELECT id FROM store WHERE owner_id = ? AND name = ?", Long.class, owner, name);
        return new StoreFixture(store, login, authorization(login));
    }

    private long createStaff(long owner, long store) {
        String login = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO staff (owner_id, login_id, password_hash, display_name, created_at, updated_at)
                VALUES (?, ?, 'test-hash', '재고 테스트 점원', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, owner, login);
        long staff = jdbc.queryForObject("SELECT id FROM staff WHERE login_id = ?", Long.class, login);
        jdbc.update("""
                INSERT INTO staff_assignment (staff_id, store_id, created_at, updated_at)
                VALUES (?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, staff, store);
        return staff;
    }

    /** 결제 연동 없이 인증 조건에 필요한 유효 이용권만 테스트 DB에 적재한다. */
    private void grantEntitlement(long owner) {
        String key = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO payment (owner_id, provider_code, request_key, merchant_order_id,
                                     amount, status, requested_at, approved_at)
                VALUES (?, 'KAKAOPAY', ?, ?, 10000, 'APPROVED', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, owner, key, key);
        long payment = jdbc.queryForObject("SELECT id FROM payment WHERE merchant_order_id = ?", Long.class, key);
        jdbc.update("""
                INSERT INTO entitlement (owner_id, payment_id, acquired_at, starts_at, expires_at)
                VALUES (?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6) - INTERVAL 1 DAY,
                        UTC_TIMESTAMP(6) + INTERVAL 1 DAY)
                """, owner, payment);
    }

    private LoginSessions.Login startLogin(long accountId, AccountRole role) {
        LoginSessions.Login login = sessions.start(accountId, role);
        logins.add(login);
        return login;
    }

    private String authorization(LoginSessions.Login login) {
        return "Bearer " + tokens.issue(login.principal()).accessToken();
    }

    private long balanceValue(long item, String column) {
        String sql = switch (column) {
            case "quantity" -> "SELECT quantity FROM stock_balance WHERE item_id = ?";
            case "version" -> "SELECT version FROM stock_balance WHERE item_id = ?";
            default -> throw new IllegalArgumentException("알 수 없는 재고 필드");
        };
        return jdbc.queryForObject(sql, Long.class, item);
    }

    private long movementCount(long item) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM stock_movement m JOIN stock_balance b ON b.id = m.stock_balance_id
                WHERE b.item_id = ?
                """, Long.class, item);
    }

    private long stepCount(long store, String code) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM store_onboarding_step
                WHERE store_id = ? AND step_code = ? AND completed_at IS NOT NULL
                """, Long.class, store, code);
    }

    private static String items(StoreFixture fixture) {
        return "/api/stores/" + fixture.storeId() + "/items";
    }

    private record StoreFixture(long storeId, LoginSessions.Login login, String authorization) {}
}
