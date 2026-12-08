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
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.inventory.entity.StockMovement;
import com.stockflow.stockflow.inventory.enums.MovementType;
import com.stockflow.stockflow.inventory.service.StockChangeService;
import jakarta.persistence.EntityManager;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class InventoryApiIntegrationTest {
    private static final String ITEM_JSON = """
            {"name":"원두","baseUnit":"G","itemKind":"INGREDIENT","defaultSaleUnitPrice":null,
             "shortageThreshold":10,"overstockThreshold":30}
            """;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired StockChangeService changes;
    @Autowired TransactionTemplate transaction;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired EntityManager entityManager;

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
        createItem(createStore(fixture.login()));
    }

    /** 공통 페이지 상한의 빈 결과와 상한을 초과한 요청 오류를 확인한다. */
    @Test
    void enforcesTheSharedItemPageLimit() throws Exception {
        StoreFixture fixture = createStore();
        createItem(fixture);

        mvc.perform(get(items(fixture)).param("page", "21474836").param("size", "100")
                        .header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isEmpty())
                .andExpect(jsonPath("$.data.totalElements").value(1));
        mvc.perform(get(items(fixture)).param("page", "21474837").param("size", "1")
                        .header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("page"))
                .andExpect(jsonPath("$.errors[0].code").value("OUT_OF_RANGE"));
    }

    /** 실제 목록 쿼리가 점포 범위, ID 정렬과 두 번째 페이지의 오프셋을 적용하는지 확인한다. */
    @Test
    void pagesActiveItemsWithJpaPaging() throws Exception {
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

    /** 공통 변경 서비스를 두 트랜잭션에서 직접 호출해 마지막 재고의 동시 차감을 확인한다. */
    @Test
    void allowsOnlyOneConcurrentDeductionOfTheLastUnit() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        initialStock(fixture, item, 1).andExpect(status().isCreated());
        long initialVersion = balanceValue(item, "version");
        long initialMovementCount = movementCount(item);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
            Future<Boolean> first = workers.submit(() -> deductLastUnit(fixture, item, ready, start));
            Future<Boolean> second = workers.submit(() -> deductLastUnit(fixture, item, ready, start));
            boolean bothTransactionsReady = ready.await(10, TimeUnit.SECONDS);
            start.countDown();
            assertThat(bothTransactionsReady).isTrue();
            assertThat(List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }

        assertThat(balanceValue(item, "quantity")).isZero();
        assertThat(balanceValue(item, "version")).isEqualTo(initialVersion + 1);
        assertThat(movementCount(item)).isEqualTo(initialMovementCount + 1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM stock_movement m JOIN stock_balance b ON b.id = m.stock_balance_id
                WHERE b.item_id = ? AND m.balance_version = ? AND m.movement_type = 'OTHER_ISSUE'
                  AND m.quantity_before = 1 AND m.quantity_delta = -1 AND m.quantity_after = 0
                """, Long.class, item, initialVersion + 1)).isEqualTo(1);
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

    /** 삭제된 품목은 유효한 원본만 정정·취소할 수 있고 삭제 상태는 유지된다. */
    @Test
    void permitsValidRevisionsForDeletedItemsWithoutReopeningThem() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        long original = recordReceipt(fixture, item);
        StoreFixture otherStore = createStore(fixture.login());
        long otherOriginal = recordReceipt(otherStore, createItem(otherStore));
        grantEntitlement(fixture.login().principal().accountId());
        mvc.perform(delete(items(fixture) + "/{id}", item)
                        .header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isNoContent());

        assertThatThrownBy(() -> reviseReceipt(fixture, item, otherOriginal, MovementType.CORRECTION, 80))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.code()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND));
        assertThatThrownBy(() -> recordReceipt(fixture, item))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.code()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND));
        assertThat(balanceValue(item, "quantity")).isEqualTo(100);

        reviseReceipt(fixture, item, original, MovementType.CORRECTION, 80);
        assertThat(balanceValue(item, "quantity")).isEqualTo(80);
        reviseReceipt(fixture, item, original, MovementType.CANCELLATION, 0);
        assertThat(balanceValue(item, "quantity")).isZero();
        assertThatThrownBy(() -> reviseReceipt(fixture, item, original, MovementType.CANCELLATION, 0))
                .isInstanceOfSatisfying(BusinessException.class,
                        error -> assertThat(error.code()).isEqualTo(ErrorCode.CONFLICT));
        assertThat(balanceValue(item, "version")).isEqualTo(3);
        assertThat(movementCount(item)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT deleted_at IS NOT NULL FROM item WHERE id = ?",
                Boolean.class, item)).isTrue();
    }

    /** 다른 정정이 먼저 커밋되면 두 번째 요청은 잠금 이후의 유효 수량으로 차이를 계산한다. */
    @Test
    void calculatesRevisionDeltaFromTheLatestEffectiveQuantity() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        long original = recordReceipt(fixture, item);

        transaction.executeWithoutResult(status -> {
            // 두 번째 요청의 스냅샷을 먼저 만들고, 별도 트랜잭션에서 첫 정정을 커밋한다.
            assertThat(balanceValue(item, "quantity")).isEqualTo(100);
            independentTransaction().executeWithoutResult(other ->
                    reviseReceipt(fixture, item, original, MovementType.CORRECTION, 80));

            StockMovement second = reviseReceipt(fixture, item, original, MovementType.CORRECTION, 70);
            assertThat(second.getQuantityDelta()).isEqualTo(-10);
        });

        assertThat(balanceValue(item, "quantity")).isEqualTo(70);
        assertThat(balanceValue(item, "version")).isEqualTo(3);
        assertThat(movementCount(item)).isEqualTo(3);
        assertThat(jdbc.queryForList("""
                SELECT quantity_delta FROM stock_movement
                WHERE revises_movement_id = ? ORDER BY balance_version
                """, Long.class, original)).containsExactly(-20L, -10L);
    }

    /** 판매 정정은 잠금 이후의 유효 판매량과 매출액을 같이 사용한다. */
    @Test
    void calculatesSaleRevisionFromTheLatestEffectiveQuantityAndAmount() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        initialStock(fixture, item, 100).andExpect(status().isCreated());
        long original = transaction.execute(status -> changes.apply(fixture.login().principal(), fixture.storeId(),
                item, MovementType.SALE, -100, Instant.now(),
                new StockMovement.Source(null, null, null, null, 10L, 1_000L)).getId());

        transaction.executeWithoutResult(status -> {
            assertThat(balanceValue(item, "quantity")).isZero();
            independentTransaction().executeWithoutResult(other ->
                    reviseSale(fixture, item, original, 80, 800));

            StockMovement second = reviseSale(fixture, item, original, 70, 700);
            assertThat(second.getQuantityDelta()).isEqualTo(10);
            assertThat(second.getSalesAmountDelta()).isEqualTo(-100);
        });

        assertThat(balanceValue(item, "quantity")).isEqualTo(30);
        assertThat(balanceValue(item, "version")).isEqualTo(4);
        assertThat(movementCount(item)).isEqualTo(4);
        assertThat(jdbc.queryForList("""
                SELECT sales_amount_delta FROM stock_movement
                WHERE revises_movement_id = ? ORDER BY balance_version
                """, Long.class, original)).containsExactly(-200L, -100L);
    }

    /** 이미 조회한 품목이 다른 트랜잭션에서 삭제되면 신규 재고 변동을 거절한다. */
    @Test
    void rejectsNewMovementWhenAnAlreadyLoadedItemIsDeletedByAnotherTransaction() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            Item loaded = entityManager.find(Item.class, item);
            assertThat(loaded.getDeletedAt()).isNull();
            // 삭제를 별도 트랜잭션에서 먼저 커밋해 기존 관리 객체의 상태를 오래되게 만든다.
            independentTransaction().executeWithoutResult(other -> jdbc.update(
                    "UPDATE item SET deleted_at = UTC_TIMESTAMP(6) WHERE id = ?", item));
            changes.apply(fixture.login().principal(), fixture.storeId(), item,
                    MovementType.RECEIPT, 1, Instant.now(), StockMovement.Source.none());
        })).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.code()).isEqualTo(ErrorCode.RESOURCE_NOT_FOUND));
        assertThat(balanceValue(item, "version")).isZero();
        assertThat(movementCount(item)).isZero();
    }

    /** 실사 버전 비교와 수량 차이 계산이 잠근 현재고를 기준으로 이뤄지는지 확인한다. */
    @Test
    void checksStocktakeVersionAgainstLatestLockedBalanceAndDerivesTheDelta() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        initialStock(fixture, item, 5).andExpect(status().isCreated());
        long balanceId = jdbc.queryForObject("SELECT id FROM stock_balance WHERE item_id = ?", Long.class, item);

        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            StockBalance loaded = entityManager.find(StockBalance.class, balanceId);
            assertThat(loaded.getVersion()).isEqualTo(1);
            independentTransaction().executeWithoutResult(other -> applyDelta(fixture, item, -1));
            applyStocktake(fixture, item, 1, 7);
        })).isInstanceOfSatisfying(BusinessException.class,
                error -> assertThat(error.code()).isEqualTo(ErrorCode.STOCKTAKE_STALE));
        assertThat(balanceValue(item, "quantity")).isEqualTo(4);
        assertThat(balanceValue(item, "version")).isEqualTo(2);
        assertThat(movementCount(item)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stocktake WHERE stock_balance_id = ?",
                Long.class, balanceId)).isZero();

        StockMovement movement = transaction.execute(status -> applyStocktake(fixture, item, 2, 7));
        assertThat(movement.getQuantityDelta()).isEqualTo(3);
        assertThat(balanceValue(item, "quantity")).isEqualTo(7);
        assertThat(balanceValue(item, "version")).isEqualTo(3);
        assertThat(movementCount(item)).isEqualTo(3);
    }

    /** 같은 시작 버전의 실사 두 건은 하나만 반영되고, 뒤 요청은 실사 기록을 남기지 않는다. */
    @Test
    void acceptsOnlyOneConcurrentStocktakeForTheSameVersion() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        initialStock(fixture, item, 5).andExpect(status().isCreated());

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
            Future<Boolean> first = workers.submit(() -> startStocktake(fixture, item, ready, start));
            Future<Boolean> second = workers.submit(() -> startStocktake(fixture, item, ready, start));
            boolean bothReady = ready.await(10, TimeUnit.SECONDS);
            start.countDown();
            assertThat(bothReady).isTrue();
            assertThat(List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }

        assertThat(balanceValue(item, "quantity")).isEqualTo(7);
        assertThat(balanceValue(item, "version")).isEqualTo(2);
        assertThat(movementCount(item)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM stocktake t JOIN stock_balance b ON b.id = t.stock_balance_id
                WHERE b.item_id = ?
                """, Long.class, item)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM stock_movement m JOIN stocktake t ON t.id = m.stocktake_id
                JOIN stock_balance b ON b.id = t.stock_balance_id
                WHERE b.item_id = ? AND m.movement_type = 'STOCKTAKE_ADJUSTMENT'
                  AND m.balance_version = 2 AND m.quantity_delta = 2 AND t.expected_version = 1
                """, Long.class, item)).isEqualTo(1);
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

    /** 필수 nullable 필드의 명시적 null은 등록과 수정에서 허용한다. */
    @Test
    void acceptsExplicitNullForRequiredNullableItemFields() throws Exception {
        StoreFixture fixture = createStore();
        String explicitNulls = """
                {"name":"우유","baseUnit":"ML","itemKind":"INGREDIENT","defaultSaleUnitPrice":null,
                 "shortageThreshold":null,"overstockThreshold":null}
                """;
        postItem(fixture, explicitNulls).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.defaultSaleUnitPrice").hasJsonPath())
                .andExpect(jsonPath("$.data.shortageThreshold").hasJsonPath())
                .andExpect(jsonPath("$.data.overstockThreshold").hasJsonPath());

        long item = createItem(fixture);
        mvc.perform(put(items(fixture) + "/{id}", item).header(HttpHeaders.AUTHORIZATION, fixture.authorization())
                        .contentType(MediaType.APPLICATION_JSON).content(explicitNulls.replace("우유", "원두")))
                .andExpect(status().isOk());
        // 응답뿐 아니라 DB에서 명시적 null이 기존 경고 기준을 비웠는지 확인한다.
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM item
                WHERE id = ? AND default_sale_unit_price IS NULL
                  AND shortage_threshold IS NULL AND overstock_threshold IS NULL
                """, Long.class, item)).isEqualTo(1);
    }

    /** POST·PUT에서 필수 nullable 필드를 하나씩 생략해 오류와 기존 설정 보존을 확인한다. */
    @Test
    void rejectsOmittedNullableItemFieldsWithoutOverwritingExistingValues() throws Exception {
        StoreFixture fixture = createStore();
        String settings = ITEM_JSON.replace("\"defaultSaleUnitPrice\":null", "\"defaultSaleUnitPrice\":100");
        byte[] body = postItem(fixture, settings).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsByteArray();
        long item = json.readTree(body).get("data").get("id").asLong();

        for (String field : List.of("defaultSaleUnitPrice", "shortageThreshold", "overstockThreshold")) {
            ObjectNode request = (ObjectNode) json.readTree(settings);
            request.remove(field);
            request.put("name", "누락 검증 품목");
            postItem(fixture, json.writeValueAsString(request)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value(field))
                    .andExpect(jsonPath("$.errors[0].code").value("REQUIRED"));

            mvc.perform(put(items(fixture) + "/{id}", item)
                            .header(HttpHeaders.AUTHORIZATION, fixture.authorization())
                            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(request)))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value(field))
                    .andExpect(jsonPath("$.errors[0].code").value("REQUIRED"));
        }
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM item WHERE id = ? AND name = '원두'
                  AND default_sale_unit_price = 100 AND shortage_threshold = 10 AND overstock_threshold = 30
                """, Long.class, item)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM item WHERE store_id = ?",
                Long.class, fixture.storeId())).isEqualTo(1);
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
            // 정정·취소 행이 원본 변동을 참조하므로 원본보다 먼저 삭제한다.
            jdbc.update("""
                    DELETE m FROM stock_movement m JOIN stock_balance b ON b.id = m.stock_balance_id
                    JOIN store s ON s.id = b.store_id
                    WHERE s.owner_id = ? AND m.revises_movement_id IS NOT NULL
                    """, owner);
            jdbc.update("""
                    DELETE m FROM stock_movement m JOIN stock_balance b ON b.id = m.stock_balance_id
                    JOIN store s ON s.id = b.store_id WHERE s.owner_id = ?
                    """, owner);
            jdbc.update("""
                    DELETE t FROM stocktake t JOIN stock_balance b ON b.id = t.stock_balance_id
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

    /** 초기 재고 API의 점포 잠금을 거치지 않고 각 작업자의 트랜잭션에서 1개를 차감한다. */
    private boolean deductLastUnit(StoreFixture fixture, long item, CountDownLatch ready, CountDownLatch start) {
        try {
            transaction.executeWithoutResult(status -> {
                ready.countDown();
                try {
                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("동시 차감 시작 신호가 도착하지 않았습니다.");
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("동시 차감 준비가 중단됐습니다.", interrupted);
                }
                applyDelta(fixture, item, -1);
            });
            return true;
        } catch (BusinessException denied) {
            assertThat(denied.code()).isEqualTo(ErrorCode.INSUFFICIENT_STOCK);
            return false;
        }
    }

    /** 서로 다른 트랜잭션의 커밋 결과가 필요한 검증에 사용한다. */
    private TransactionTemplate independentTransaction() {
        TransactionTemplate independent = new TransactionTemplate(transactionManager);
        independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return independent;
    }

    /** 입고 API 없이 정정·취소 검증에 필요한 입고 원본을 만든다. */
    private long recordReceipt(StoreFixture fixture, long item) {
        return transaction.execute(status -> changes.apply(fixture.login().principal(), fixture.storeId(),
                item, MovementType.RECEIPT, 100, Instant.now(), StockMovement.Source.none()).getId());
    }

    /** 정정·취소 잠금을 획득한 뒤 입고 원본과 후속 변동에서 직전 유효 수량을 계산한다. */
    private StockMovement reviseReceipt(StoreFixture fixture, long item, long original,
                                        MovementType type, long targetQuantity) {
        return transaction.execute(status -> changes.applyRevision(fixture.login().principal(), fixture.storeId(),
                item, type, original, "실입고 수량 확인", Instant.now(), reference -> {
                    // 이전의 일반 조회 스냅샷과 관계없이 최신 커밋된 변동 행을 읽는다.
                    long effectiveQuantity = jdbc.queryForList("""
                            SELECT quantity_delta FROM stock_movement
                            WHERE id = ? OR revises_movement_id = ?
                            FOR UPDATE
                            """, Long.class, reference.getId(), reference.getId()).stream()
                            .mapToLong(Long::longValue)
                            .sum();
                    return new StockChangeService.RevisionDelta(targetQuantity - effectiveQuantity, null);
                }));
    }

    /** 잠금 이후 최신 판매 변동을 읽어 반납할 재고와 매출 차이를 계산한다. */
    private StockMovement reviseSale(StoreFixture fixture, long item, long original,
                                     long targetQuantity, long targetAmount) {
        return transaction.execute(status -> changes.applyRevision(fixture.login().principal(), fixture.storeId(),
                item, MovementType.CORRECTION, original, "실판매 수량 확인", Instant.now(), reference -> {
                    var effectiveChanges = jdbc.queryForList("""
                            SELECT quantity_delta, sales_amount_delta FROM stock_movement
                            WHERE id = ? OR revises_movement_id = ?
                            FOR UPDATE
                            """, reference.getId(), reference.getId());
                    long effectiveQuantity = effectiveChanges.stream()
                            .mapToLong(row -> ((Number) row.get("quantity_delta")).longValue())
                            .sum();
                    long effectiveAmount = effectiveChanges.stream()
                            .mapToLong(row -> ((Number) row.get("sales_amount_delta")).longValue())
                            .sum();
                    return new StockChangeService.RevisionDelta(-targetQuantity - effectiveQuantity,
                            targetAmount - effectiveAmount);
                }));
    }

    /** 실사 기록 저장을 공통 서비스에 맡겨 품목과 현재고 잠금 이후에 실행하도록 한다. */
    private StockMovement applyStocktake(StoreFixture fixture, long item, long version, long counted) {
        return changes.applyStocktake(fixture.login().principal(), fixture.storeId(),
                item, version, counted, Instant.now());
    }

    /** 각각의 트랜잭션에서 같은 실사 시작 버전을 적용한다. */
    private boolean startStocktake(StoreFixture fixture, long item, CountDownLatch ready, CountDownLatch start)
            throws InterruptedException {
        ready.countDown();
        assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
        try {
            transaction.executeWithoutResult(status -> applyStocktake(fixture, item, 1, 7));
            return true;
        } catch (BusinessException denied) {
            assertThat(denied.code()).isEqualTo(ErrorCode.STOCKTAKE_STALE);
            return false;
        }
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
