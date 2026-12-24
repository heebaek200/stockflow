package com.stockflow.stockflow.inventory;

import com.stockflow.stockflow.account.OwnerFixture;


import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockflow.stockflow.inventory.dto.StockReceiptResponse;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.security.AccessTokens;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.billing.enums.RefundStatus;
import com.stockflow.stockflow.billing.service.EntitlementService;
import com.stockflow.stockflow.billing.service.PaymentTransactions;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.inventory.entity.StockMovement;
import com.stockflow.stockflow.inventory.dto.StockDeductionRequest;
import com.stockflow.stockflow.inventory.dto.StockReceiptRequest;
import com.stockflow.stockflow.inventory.dto.StockRevisionRequest;
import com.stockflow.stockflow.inventory.dto.StocktakeRequest;
import com.stockflow.stockflow.inventory.enums.MovementType;
import com.stockflow.stockflow.inventory.service.StockChangeService;
import com.stockflow.stockflow.inventory.service.StockDeductionService;
import com.stockflow.stockflow.inventory.service.InventoryService;
import com.stockflow.stockflow.inventory.service.StockReceiptService;
import com.stockflow.stockflow.inventory.service.StockRevisionService;
import com.stockflow.stockflow.inventory.service.StocktakeService;
import com.stockflow.stockflow.notification.entity.Notification;
import com.stockflow.stockflow.notification.repository.NotificationRepository;
import com.stockflow.stockflow.recommendation.enums.ForecastBasis;
import com.stockflow.stockflow.recommendation.enums.SafetyStockBasis;
import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService;
import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService.Settings;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.persistence.EntityManager;
import java.util.Map;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.mock.web.MockHttpServletResponse;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.session_factory.statement_inspector="
        + "com.stockflow.stockflow.inventory.InventoryApiIntegrationTest$AccessOrderInspector")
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
    @Autowired StockDeductionService deductions;
    @Autowired InventoryService inventory;
    @Autowired StockReceiptService receipts;
    @Autowired StocktakeService stocktakes;
    @Autowired StockRevisionService revisions;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean NotificationRepository notifications;
    @Autowired ItemReorderSettingService reorderSettings;
    @Autowired EntitlementService entitlements;
    @Autowired PaymentTransactions paymentTransactions;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean Clock clock;
    @Autowired TransactionTemplate transaction;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired EntityManager entityManager;

    private final List<Long> owners = new ArrayList<>();
    private final List<LoginSessions.Login> logins = new ArrayList<>();

    public static class AccessOrderInspector implements StatementInspector {
        private static final ThreadLocal<List<String>> STATEMENTS = new ThreadLocal<>();
        private static final ThreadLocal<Runnable> BEFORE_ITEM_LOCK = new ThreadLocal<>();

        @Override
        public String inspect(String sql) {
            List<String> statements = STATEMENTS.get();
            Runnable beforeItemLock = BEFORE_ITEM_LOCK.get();
            if (statements != null || beforeItemLock != null) {
                String normalized = sql.toLowerCase(Locale.ROOT);
                boolean locksRows = normalized.contains(" for update");
                if (statements != null && (locksRows || normalized.contains(" from entitlement "))) {
                    statements.add(normalized);
                }
                if (beforeItemLock != null && locksRows && normalized.contains(" from item ")) {
                    beforeItemLock.run();
                }
            }
            return sql;
        }
    }

    /** 매분 0초를 기다리지 않고 CI에서 정리 중 실행될 예약 작업이 없는지 확인한다. */
    @Test
    void doesNotScheduleBackgroundJobsInCi(@Autowired ObjectProvider<ScheduledTaskHolder> holders) {
        assertThat(holders.stream().flatMap(holder -> holder.getScheduledTasks().stream())).isEmpty();
    }

    /** 발송 시각이 지난 부족 재고와 즉시 알림을 정리해 다음 테스트에 남기지 않는다. */
    @Test
    void removesShortageFixturesAfterAlertTime() throws Exception {
        StoreFixture fixture = createStore();
        jdbc.update("UPDATE store SET stock_alert_time = '00:00:00', stock_header_enabled = TRUE WHERE id = ?",
                fixture.storeId());
        long item = createItem(fixture);
        initialStock(fixture, item, 11).andExpect(status().isCreated());
        transaction.executeWithoutResult(status -> applyDelta(fixture, item, -7));
        assertThat(balanceValue(item, "quantity")).isEqualTo(4);
        assertThat(stockAlertCount(fixture.storeId(), item)).isEqualTo(1);

        removeFixtures();

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE item_id = ?", Long.class, item)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stock_balance WHERE item_id = ?", Long.class, item)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM item WHERE id = ?", Long.class, item)).isZero();
    }

    /** 공통 재고 변경으로 부족 상태에 처음 진입하면 같은 트랜잭션에 알림을 저장한다. */
    @Test
    void createsStockShortageNotificationWhenBalanceEntersShortageState() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        initialStock(fixture, item, 11).andExpect(status().isCreated());

        transaction.executeWithoutResult(status -> applyDelta(fixture, item, -2));
        transaction.executeWithoutResult(status -> applyDelta(fixture, item, -1));

        assertThat(jdbc.queryForList("""
                SELECT type_code, event_key, header_visible
                FROM notification WHERE owner_id = ? AND store_id = ? AND item_id = ?
                """, fixture.login().principal().accountId(), fixture.storeId(), item))
                .singleElement()
                .satisfies(notification -> {
                    assertThat(notification.get("type_code")).isEqualTo("STOCK_SHORTAGE");
                    assertThat(notification.get("event_key").toString())
                            .startsWith("stock:" + fixture.storeId() + ":item:" + item + ":STOCK_SHORTAGE:");
                    assertThat(notification.get("header_visible")).isEqualTo(true);
                });
    }

    /** 알림 생성 뒤 업무 트랜잭션이 실패하면 재고 변동과 알림을 함께 롤백한다. */
    @Test
    void rollsBackStockAlertWhenInventoryTransactionFailsAfterAlertCreation() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        initialStock(fixture, item, 29).andExpect(status().isCreated());

        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            changes.apply(fixture.login().principal(), fixture.storeId(), item, MovementType.RECEIPT,
                    2L, Instant.parse("2026-12-14T01:00:00Z"), StockMovement.Source.none());
            throw new IllegalStateException("업무 후속 처리 실패 재현");
        })).isInstanceOf(IllegalStateException.class)
                .hasMessage("업무 후속 처리 실패 재현");

        assertThat(balanceValue(item, "quantity")).isEqualTo(29);
        assertThat(movementCount(item)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification WHERE item_id = ?", Long.class, item))
                .isZero();
    }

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

    /** 점포 등록 API 성공 시 STORE_REGISTRATION 완료 시각을 기록한다. */
    @Test
    void recordsStoreRegistrationStepWhenStoreIsCreated() throws Exception {
        StoreFixture fixture = createStore();

        ResultActions response = mvc.perform(post("/api/stores")
                        .header(HttpHeaders.AUTHORIZATION, fixture.authorization())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"첫 매장\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("첫 매장"));
        long createdStoreId = json.readTree(response.andReturn().getResponse().getContentAsByteArray())
                .get("data").get("id").asLong();

        assertThat(stepCount(createdStoreId, "STORE_REGISTRATION")).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT completed_at FROM store_onboarding_step
                WHERE store_id = ? AND step_code = 'STORE_REGISTRATION'
                """, LocalDateTime.class, createdStoreId)).isNotNull();
    }

    /** 점포 정보 저장 시 누락된 등록 단계를 완료하고 이후 수정에서는 완료 시각을 유지한다. */
    @Test
    void completesMissingStoreRegistrationStepWhenStoreInfoIsSaved() throws Exception {
        StoreFixture fixture = createStore();
        jdbc.update("DELETE FROM store_onboarding_step WHERE store_id = ? AND step_code = 'STORE_REGISTRATION'",
                fixture.storeId());

        mvc.perform(put("/api/stores/{storeId}", fixture.storeId())
                        .header(HttpHeaders.AUTHORIZATION, fixture.authorization())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"점포 정보 저장\",\"areaCode\":null,\"salesBand\":null,\"sizeBand\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("점포 정보 저장"));

        LocalDateTime firstCompletedAt = jdbc.queryForObject("""
                SELECT completed_at FROM store_onboarding_step
                WHERE store_id = ? AND step_code = 'STORE_REGISTRATION'
                """, LocalDateTime.class, fixture.storeId());
        assertThat(firstCompletedAt).isNotNull();
        assertThat(stepCount(fixture.storeId(), "STORE_REGISTRATION")).isEqualTo(1);

        mvc.perform(put("/api/stores/{storeId}", fixture.storeId())
                        .header(HttpHeaders.AUTHORIZATION, fixture.authorization())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"점포 정보 재저장\",\"areaCode\":null,\"salesBand\":null,\"sizeBand\":null}"))
                .andExpect(status().isOk());

        assertThat(jdbc.queryForObject("""
                SELECT completed_at FROM store_onboarding_step
                WHERE store_id = ? AND step_code = 'STORE_REGISTRATION'
                """, LocalDateTime.class, fixture.storeId())).isEqualTo(firstCompletedAt);
    }

    /** 저장된 진행 상태를 단계 순서와 함께 새 로그인에서도 조회한다. */
    @Test
    void returnsOnboardingStepsInContractOrderAfterRelogin() throws Exception {
        StoreFixture owner = createStore();
        long registeredStoreId = createdId(mvc.perform(post("/api/stores")
                        .header(HttpHeaders.AUTHORIZATION, owner.authorization())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"첫 설정 조회점\"}"))
                .andExpect(status().isCreated()));
        StoreFixture store = new StoreFixture(registeredStoreId, owner.login(), owner.authorization());
        mvc.perform(get("/api/stores/{storeId}/onboarding", registeredStoreId)
                        .header(HttpHeaders.AUTHORIZATION, owner.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.steps.length()").value(5))
                .andExpect(jsonPath("$.data.steps[0].stepCode").value("STORE_REGISTRATION"))
                .andExpect(jsonPath("$.data.steps[0].completedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.steps[1].completedAt").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.steps[2].completedAt").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.steps[3].completedAt").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.steps[4].completedAt").value(org.hamcrest.Matchers.nullValue()));
        long itemId = createItem(store);
        initialStock(store, itemId, 0).andExpect(status().isCreated());

        LoginSessions.Login relogin = startLogin(owner.login().principal().accountId(), AccountRole.OWNER);
        ResultActions response = mvc.perform(get("/api/stores/{storeId}/onboarding", registeredStoreId)
                        .header(HttpHeaders.AUTHORIZATION, authorization(relogin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.storeId").value(registeredStoreId))
                .andExpect(jsonPath("$.data.steps.length()").value(5))
                .andExpect(jsonPath("$.data.steps[0].stepCode").value("STORE_REGISTRATION"))
                .andExpect(jsonPath("$.data.steps[0].completedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.steps[1].stepCode").value("ITEM_SETUP"))
                .andExpect(jsonPath("$.data.steps[1].completedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.steps[2].stepCode").value("INITIAL_STOCK"))
                .andExpect(jsonPath("$.data.steps[2].completedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.steps[3].stepCode").value("REORDER_SETTINGS"))
                .andExpect(jsonPath("$.data.steps[3].completedAt").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.steps[4].stepCode").value("ALERT_SETTINGS"))
                .andExpect(jsonPath("$.data.steps[4].completedAt").value(org.hamcrest.Matchers.nullValue()));

        String completedAt = json.readTree(response.andReturn().getResponse().getContentAsByteArray())
                .path("data").path("steps").get(0).path("completedAt").asText();
        assertThat(java.time.OffsetDateTime.parse(completedAt).getOffset()).isEqualTo(ZoneOffset.UTC);
        assertThat(stepCount(registeredStoreId, "STORE_REGISTRATION")).isEqualTo(1);
        assertThat(stepCount(registeredStoreId, "ITEM_SETUP")).isEqualTo(1);
        assertThat(stepCount(registeredStoreId, "INITIAL_STOCK")).isEqualTo(1);
        assertThat(stepCount(registeredStoreId, "REORDER_SETTINGS")).isZero();
        assertThat(stepCount(registeredStoreId, "ALERT_SETTINGS")).isZero();
    }

    /** 점포 등록부터 설정 확인까지 완료하고 중간·완료 재로그인에서도 상태를 보존한다. */
    @Test
    void completesEntireOnboardingFlowAndPersistsItAfterRelogin() throws Exception {
        StoreFixture owner = createStore();
        long storeId = createdId(mvc.perform(post("/api/stores")
                        .header(HttpHeaders.AUTHORIZATION, owner.authorization())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"전체 첫 설정 점포\"}"))
                .andExpect(status().isCreated()));
        StoreFixture store = new StoreFixture(storeId, owner.login(), owner.authorization());

        mvc.perform(get("/api/stores/{storeId}/onboarding", storeId)
                        .header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.steps.length()").value(5))
                .andExpect(jsonPath("$.data.steps[0].completedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.steps[1].completedAt").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.steps[2].completedAt").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.steps[3].completedAt").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.steps[4].completedAt").value(org.hamcrest.Matchers.nullValue()));

        Instant firstSetupInstant = Instant.ofEpochSecond(Instant.now().getEpochSecond() + 30, 123_456_789);
        org.mockito.Mockito.doReturn(firstSetupInstant).when(clock).instant();
        long firstItem = createItem(store);
        initialStock(store, firstItem, 0).andExpect(status().isCreated());

        ResultActions midway = mvc.perform(get("/api/stores/{storeId}/onboarding", storeId)
                        .header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.steps[0].completedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.steps[1].completedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.steps[2].completedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.steps[3].completedAt").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.steps[4].completedAt").value(org.hamcrest.Matchers.nullValue()));
        String itemSetupAt = json.readTree(midway.andReturn().getResponse().getContentAsByteArray())
                .path("data").path("steps").get(1).path("completedAt").asText();
        String initialStockAt = json.readTree(midway.andReturn().getResponse().getContentAsByteArray())
                .path("data").path("steps").get(2).path("completedAt").asText();
        assertThat(balanceValue(firstItem, "quantity")).isZero();

        LoginSessions.Login midwayLogin = startLogin(owner.login().principal().accountId(), AccountRole.OWNER);
        mvc.perform(get("/api/stores/{storeId}/onboarding", storeId)
                        .header(HttpHeaders.AUTHORIZATION, authorization(midwayLogin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.steps[1].completedAt").value(itemSetupAt))
                .andExpect(jsonPath("$.data.steps[2].completedAt").value(initialStockAt));
        mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, authorization(midwayLogin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ownerContext.onboardingComplete").value(false));

        org.mockito.Mockito.doReturn(firstSetupInstant.plusSeconds(60)).when(clock).instant();
        String secondItemJson = ITEM_JSON.replace("\"원두\"", "\"우유\"");
        long secondItem = createdId(postItem(store, secondItemJson).andExpect(status().isCreated()));
        initialStock(store, secondItem, 4).andExpect(status().isCreated());
        mvc.perform(get("/api/stores/{storeId}/onboarding", storeId)
                        .header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.steps[1].completedAt").value(itemSetupAt))
                .andExpect(jsonPath("$.data.steps[2].completedAt").value(initialStockAt));
        assertThat(balanceValue(secondItem, "quantity")).isEqualTo(4);

        String reorderSettingsPath = items(store) + "/" + firstItem + "/reorder-settings";
        mvc.perform(get(reorderSettingsPath).header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lookbackDays").value(28))
                .andExpect(jsonPath("$.data.coverageDays").value(7));
        assertThat(settingCount(firstItem)).isZero();
        expectStockAlerts(stockAlertsPath(storeId), store, true, true, "09:00");

        mvc.perform(put("/api/stores/{storeId}/onboarding/{stepCode}/confirmation",
                        storeId, "REORDER_SETTINGS")
                        .header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.steps[3].completedAt").isNotEmpty());
        mvc.perform(put("/api/stores/{storeId}/onboarding/{stepCode}/confirmation",
                        storeId, "ALERT_SETTINGS")
                        .header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.steps[4].completedAt").isNotEmpty());
        assertThat(settingCount(firstItem)).isZero();
        expectStockAlerts(stockAlertsPath(storeId), store, true, true, "09:00");

        LoginSessions.Login completedLogin = startLogin(owner.login().principal().accountId(), AccountRole.OWNER);
        mvc.perform(get("/api/stores/{storeId}/onboarding", storeId)
                        .header(HttpHeaders.AUTHORIZATION, authorization(completedLogin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.steps.length()").value(5))
                .andExpect(jsonPath("$.data.steps[0].stepCode").value("STORE_REGISTRATION"))
                .andExpect(jsonPath("$.data.steps[0].completedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.steps[1].stepCode").value("ITEM_SETUP"))
                .andExpect(jsonPath("$.data.steps[1].completedAt").value(itemSetupAt))
                .andExpect(jsonPath("$.data.steps[2].stepCode").value("INITIAL_STOCK"))
                .andExpect(jsonPath("$.data.steps[2].completedAt").value(initialStockAt))
                .andExpect(jsonPath("$.data.steps[3].stepCode").value("REORDER_SETTINGS"))
                .andExpect(jsonPath("$.data.steps[3].completedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.steps[4].stepCode").value("ALERT_SETTINGS"))
                .andExpect(jsonPath("$.data.steps[4].completedAt").isNotEmpty());
        mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, authorization(completedLogin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ownerContext.onboardingComplete").value(true));

        assertThat(stepCount(storeId, "STORE_REGISTRATION")).isEqualTo(1);
        assertThat(stepCount(storeId, "ITEM_SETUP")).isEqualTo(1);
        assertThat(stepCount(storeId, "INITIAL_STOCK")).isEqualTo(1);
        assertThat(stepCount(storeId, "REORDER_SETTINGS")).isEqualTo(1);
        assertThat(stepCount(storeId, "ALERT_SETTINGS")).isEqualTo(1);
    }

    /** 다른 점주의 점포 진행 상태는 숨기고 저장된 단계 행을 변경하지 않는다. */
    @Test
    void rejectsOnboardingStatusForAnotherOwnersStoreWithoutChangingIt() throws Exception {
        StoreFixture owner = createStore();
        StoreFixture foreign = createStore();
        createItem(foreign);
        long before = stepCount(foreign.storeId(), "ITEM_SETUP");

        mvc.perform(get("/api/stores/{storeId}/onboarding", foreign.storeId())
                        .header(HttpHeaders.AUTHORIZATION, owner.authorization()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        assertThat(stepCount(foreign.storeId(), "ITEM_SETUP")).isEqualTo(before);
    }

    /** 유효하지 않은 점포 ID를 기존 검증 계약으로 거절한다. */
    @Test
    void rejectsInvalidStoreIdForOnboardingStatus() throws Exception {
        StoreFixture owner = createStore();

        mvc.perform(get("/api/stores/{storeId}/onboarding", 0)
                        .header(HttpHeaders.AUTHORIZATION, owner.authorization()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("storeId"));
    }

    /** 첫 결제 전 추천·알림 확인을 허용하고 같은 확인의 최초 완료 시각을 유지한다. */
    @Test
    void confirmsRecommendationAndAlertStepsIdempotentlyBeforeFirstPayment() throws Exception {
        StoreFixture store = createStore();
        Instant fixedInstant = Instant.ofEpochSecond(Instant.now().getEpochSecond() + 30, 123_456_789);
        Instant expectedStoredInstant = Instant.ofEpochSecond(fixedInstant.getEpochSecond(), 123_456_000);
        org.mockito.Mockito.doReturn(fixedInstant).when(clock).instant();
        String[] stepCodes = {"REORDER_SETTINGS", "ALERT_SETTINGS"};
        int[] indexes = {3, 4};

        for (int i = 0; i < stepCodes.length; i++) {
            String stepCode = stepCodes[i];
            int index = indexes[i];
            ResultActions first = mvc.perform(put("/api/stores/{storeId}/onboarding/{stepCode}/confirmation",
                            store.storeId(), stepCode)
                            .header(HttpHeaders.AUTHORIZATION, store.authorization()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.storeId").value(store.storeId()))
                    .andExpect(jsonPath("$.data.steps.length()").value(5))
                    .andExpect(jsonPath("$.data.steps[" + index + "].stepCode").value(stepCode))
                    .andExpect(jsonPath("$.data.steps[" + index + "].completedAt").isNotEmpty());
            String firstCompletedAt = json.readTree(first.andReturn().getResponse().getContentAsByteArray())
                    .path("data").path("steps").get(index).path("completedAt").asText();
            assertThat(java.time.OffsetDateTime.parse(firstCompletedAt).toInstant()).isEqualTo(expectedStoredInstant);
            assertThat(jdbc.queryForObject("""
                    SELECT completed_at FROM store_onboarding_step
                    WHERE store_id = ? AND step_code = ?
                    """, LocalDateTime.class, store.storeId(), stepCode).toInstant(ZoneOffset.UTC))
                    .isEqualTo(expectedStoredInstant);

            ResultActions repeated = mvc.perform(put(
                            "/api/stores/{storeId}/onboarding/{stepCode}/confirmation", store.storeId(), stepCode)
                            .header(HttpHeaders.AUTHORIZATION, store.authorization()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.steps[" + index + "].completedAt").isNotEmpty());

            String completedAt = json.readTree(repeated.andReturn().getResponse().getContentAsByteArray())
                    .path("data").path("steps").get(index).path("completedAt").asText();
            assertThat(completedAt).isEqualTo(firstCompletedAt);
            assertThat(java.time.OffsetDateTime.parse(completedAt).toInstant()).isEqualTo(expectedStoredInstant);
            assertThat(jdbc.queryForObject("""
                    SELECT completed_at FROM store_onboarding_step
                    WHERE store_id = ? AND step_code = ?
                    """, LocalDateTime.class, store.storeId(), stepCode).toInstant(ZoneOffset.UTC))
                    .isEqualTo(expectedStoredInstant);
            assertThat(stepCount(store.storeId(), stepCode)).isEqualTo(1);
        }
    }

    /** 활성 이용권이 있는 점주도 확인 요청으로 알림 단계를 완료한다. */
    @Test
    void confirmsOnboardingStepWithActiveEntitlement() throws Exception {
        StoreFixture store = createStore();
        grantEntitlement(store.login().principal().accountId());

        mvc.perform(put("/api/stores/{storeId}/onboarding/{stepCode}/confirmation",
                        store.storeId(), "ALERT_SETTINGS")
                        .header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.steps[4].stepCode").value("ALERT_SETTINGS"))
                .andExpect(jsonPath("$.data.steps[4].completedAt").isNotEmpty());

        assertThat(stepCount(store.storeId(), "ALERT_SETTINGS")).isEqualTo(1);
    }

    /** 허용되지 않은 단계 코드나 모르는 코드는 거절하고 단계 상태를 만들지 않는다. */
    @Test
    void rejectsDisallowedOnboardingConfirmationCodesWithoutChangingState() throws Exception {
        StoreFixture store = createStore();

        mvc.perform(put("/api/stores/{storeId}/onboarding/{stepCode}/confirmation",
                        0, "ALERT_SETTINGS")
                        .header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("storeId"));

        for (String stepCode : List.of("STORE_REGISTRATION", "ITEM_SETUP", "INITIAL_STOCK", "UNKNOWN")) {
            mvc.perform(put("/api/stores/{storeId}/onboarding/{stepCode}/confirmation",
                            store.storeId(), stepCode)
                            .header(HttpHeaders.AUTHORIZATION, store.authorization()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("stepCode"));
        }

        assertThat(stepCount(store.storeId(), "STORE_REGISTRATION")).isZero();
        assertThat(stepCount(store.storeId(), "ITEM_SETUP")).isZero();
        assertThat(stepCount(store.storeId(), "INITIAL_STOCK")).isZero();
        assertThat(stepCount(store.storeId(), "REORDER_SETTINGS")).isZero();
        assertThat(stepCount(store.storeId(), "ALERT_SETTINGS")).isZero();
    }

    /** 타 점포와 점원 확인을 거절하고 저장 상태를 유지한다. */
    @Test
    void rejectsForeignStoreAndStaffOnboardingConfirmationWithoutChangingState() throws Exception {
        StoreFixture owner = createStore();
        StoreFixture foreign = createStore();
        long staffId = createStaff(owner.login().principal().accountId(), owner.storeId());
        String staffAuthorization = authorization(startLogin(staffId, AccountRole.STAFF));

        mvc.perform(put("/api/stores/{storeId}/onboarding/{stepCode}/confirmation",
                        foreign.storeId(), "REORDER_SETTINGS")
                        .header(HttpHeaders.AUTHORIZATION, owner.authorization()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        mvc.perform(put("/api/stores/{storeId}/onboarding/{stepCode}/confirmation",
                        owner.storeId(), "ALERT_SETTINGS")
                        .header(HttpHeaders.AUTHORIZATION, staffAuthorization))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        assertThat(stepCount(owner.storeId(), "REORDER_SETTINGS")).isZero();
        assertThat(stepCount(owner.storeId(), "ALERT_SETTINGS")).isZero();
        assertThat(stepCount(foreign.storeId(), "REORDER_SETTINGS")).isZero();
    }

    /** 이용권 만료 뒤의 확인 변경을 거절하고 이전 완료 시각을 보존한다. */
    @Test
    void rejectsOnboardingConfirmationAfterEntitlementExpiresWithoutChangingState() throws Exception {
        StoreFixture store = createStore();
        mvc.perform(put("/api/stores/{storeId}/onboarding/{stepCode}/confirmation",
                        store.storeId(), "REORDER_SETTINGS")
                        .header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isOk());
        LocalDateTime completedAt = jdbc.queryForObject("""
                SELECT completed_at FROM store_onboarding_step
                WHERE store_id = ? AND step_code = 'REORDER_SETTINGS'
                """, LocalDateTime.class, store.storeId());

        grantEntitlement(store.login().principal().accountId());
        jdbc.update("""
                UPDATE entitlement SET expires_at = UTC_TIMESTAMP(6) - INTERVAL 1 SECOND
                WHERE owner_id = ?
                """, store.login().principal().accountId());

        mvc.perform(put("/api/stores/{storeId}/onboarding/{stepCode}/confirmation",
                        store.storeId(), "ALERT_SETTINGS")
                        .header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));

        assertThat(stepCount(store.storeId(), "REORDER_SETTINGS")).isEqualTo(1);
        assertThat(stepCount(store.storeId(), "ALERT_SETTINGS")).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT completed_at FROM store_onboarding_step
                WHERE store_id = ? AND step_code = 'REORDER_SETTINGS'
                """, LocalDateTime.class, store.storeId())).isEqualTo(completedAt);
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
        grantEntitlement(fixture.login().principal().accountId());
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
                WHERE b.item_id = ? AND m.balance_version = ? AND m.movement_type = 'CONSUMPTION_ISSUE'
                  AND m.quantity_before = 1 AND m.quantity_delta = -1 AND m.quantity_after = 0
                """, Long.class, item, initialVersion + 1)).isEqualTo(1);
    }

    /** 서로 다른 점포의 동시 출고가 알림 중복 조회의 갭 락으로 교착되지 않는다. */
    @Test
    void allowsConcurrentIssuesAcrossStoresToCreateShortageAlerts() throws Exception {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification", Long.class)).isZero();
        StoreFixture firstStore = createStore();
        StoreFixture secondStore = createStore();
        long firstItem = createItemWithThreshold(firstStore, "원두 A", 5);
        long secondItem = createItemWithThreshold(secondStore, "원두 B", 5);
        initialStock(firstStore, firstItem, 6).andExpect(status().isCreated());
        initialStock(secondStore, secondItem, 6).andExpect(status().isCreated());
        grantEntitlement(firstStore.login().principal().accountId());
        grantEntitlement(secondStore.login().principal().accountId());
        jdbc.update("UPDATE store SET stock_header_enabled = TRUE, stock_email_enabled = FALSE WHERE id IN (?, ?)",
                firstStore.storeId(), secondStore.storeId());

        runAtNotificationSaveBarrier(
                () -> deductions.createIssue(firstStore.login().principal(), firstStore.storeId(), null,
                        new StockDeductionRequest.Issue(firstItem, 2, false)),
                () -> deductions.createIssue(secondStore.login().principal(), secondStore.storeId(), null,
                        new StockDeductionRequest.Issue(secondItem, 2, false)));

        assertThat(balanceValue(firstItem, "quantity")).isEqualTo(4);
        assertThat(balanceValue(secondItem, "quantity")).isEqualTo(4);
        assertThat(movementCount(firstItem)).isEqualTo(2);
        assertThat(movementCount(secondItem)).isEqualTo(2);
        assertThat(issueMovementCount(firstItem)).isEqualTo(1);
        assertThat(issueMovementCount(secondItem)).isEqualTo(1);
        assertThat(stockAlertCount(firstStore.storeId(), firstItem)).isEqualTo(1);
        assertThat(stockAlertCount(secondStore.storeId(), secondItem)).isEqualTo(1);
    }

    /** 서로 다른 점포의 초기 재고 입력이 동시에 과잉 알림을 저장해도 모두 커밋한다. */
    @Test
    void allowsConcurrentInitialStockToCreateOverstockAlertsAcrossStores() throws Exception {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification", Long.class)).isZero();
        StoreFixture firstStore = createStore();
        StoreFixture secondStore = createStore();
        long firstItem = createItemWithThresholds(firstStore, "초기 과잉 A", null, 5);
        long secondItem = createItemWithThresholds(secondStore, "초기 과잉 B", null, 5);
        enableHeaderOnly(firstStore, secondStore);

        runAtNotificationSaveBarrier(
                () -> inventory.initialStock(firstStore.login().principal(), firstStore.storeId(), firstItem, 6),
                () -> inventory.initialStock(secondStore.login().principal(), secondStore.storeId(), secondItem, 6));

        assertConcurrentAlertResult(firstStore, firstItem, 6, 1, "STOCK_EXCESS");
        assertConcurrentAlertResult(secondStore, secondItem, 6, 1, "STOCK_EXCESS");
    }

    /** 서로 다른 점포의 입고가 동시에 과잉 알림을 저장해도 모두 커밋한다. */
    @Test
    void allowsConcurrentReceiptsToCreateOverstockAlertsAcrossStores() throws Exception {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification", Long.class)).isZero();
        StoreFixture firstStore = createStore();
        StoreFixture secondStore = createStore();
        long firstItem = createItemWithThresholds(firstStore, "입고 과잉 A", null, 5);
        long secondItem = createItemWithThresholds(secondStore, "입고 과잉 B", null, 5);
        initialStock(firstStore, firstItem, 4).andExpect(status().isCreated());
        initialStock(secondStore, secondItem, 4).andExpect(status().isCreated());
        grantEntitlement(firstStore.login().principal().accountId());
        grantEntitlement(secondStore.login().principal().accountId());
        enableHeaderOnly(firstStore, secondStore);
        StockReceiptRequest.Create firstRequest = new StockReceiptRequest.Create(Instant.parse("2026-12-14T01:00:00Z"),
                List.of(new StockReceiptRequest.Line(0, firstItem, 2)));
        StockReceiptRequest.Create secondRequest = new StockReceiptRequest.Create(Instant.parse("2026-12-14T01:00:00Z"),
                List.of(new StockReceiptRequest.Line(0, secondItem, 2)));

        runAtNotificationSaveBarrier(
                () -> receipts.create(firstStore.login().principal(), firstStore.storeId(), null, firstRequest),
                () -> receipts.create(secondStore.login().principal(), secondStore.storeId(), null, secondRequest));

        assertConcurrentAlertResult(firstStore, firstItem, 6, 2, "STOCK_EXCESS");
        assertConcurrentAlertResult(secondStore, secondItem, 6, 2, "STOCK_EXCESS");
    }

    /** 서로 다른 점포의 실사가 동시에 부족 알림을 저장해도 모두 커밋한다. */
    @Test
    void allowsConcurrentStocktakesToCreateShortageAlertsAcrossStores() throws Exception {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification", Long.class)).isZero();
        StoreFixture firstStore = createStore();
        StoreFixture secondStore = createStore();
        long firstItem = createItemWithThresholds(firstStore, "실사 부족 A", 5, null);
        long secondItem = createItemWithThresholds(secondStore, "실사 부족 B", 5, null);
        initialStock(firstStore, firstItem, 6).andExpect(status().isCreated());
        initialStock(secondStore, secondItem, 6).andExpect(status().isCreated());
        grantEntitlement(firstStore.login().principal().accountId());
        grantEntitlement(secondStore.login().principal().accountId());
        enableHeaderOnly(firstStore, secondStore);

        runAtNotificationSaveBarrier(
                () -> stocktakes.create(firstStore.login().principal(), firstStore.storeId(),
                        new StocktakeRequest.Create(firstItem, 4, 1)),
                () -> stocktakes.create(secondStore.login().principal(), secondStore.storeId(),
                        new StocktakeRequest.Create(secondItem, 4, 1)));

        assertConcurrentAlertResult(firstStore, firstItem, 4, 2, "STOCK_SHORTAGE");
        assertConcurrentAlertResult(secondStore, secondItem, 4, 2, "STOCK_SHORTAGE");
    }

    /** 서로 다른 점포의 입고 정정이 동시에 과잉 알림을 저장해도 모두 커밋한다. */
    @Test
    void allowsConcurrentReceiptCorrectionsToCreateOverstockAlertsAcrossStores() throws Exception {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification", Long.class)).isZero();
        StoreFixture firstStore = createStore();
        StoreFixture secondStore = createStore();
        long firstItem = createItemWithThresholds(firstStore, "정정 과잉 A", null, 5);
        long secondItem = createItemWithThresholds(secondStore, "정정 과잉 B", null, 5);
        initialStock(firstStore, firstItem, 4).andExpect(status().isCreated());
        initialStock(secondStore, secondItem, 4).andExpect(status().isCreated());
        grantEntitlement(firstStore.login().principal().accountId());
        grantEntitlement(secondStore.login().principal().accountId());
        StockReceiptResponse.Created firstReceipt = receipts.create(firstStore.login().principal(), firstStore.storeId(), null,
                new StockReceiptRequest.Create(Instant.parse("2026-12-14T01:00:00Z"),
                        List.of(new StockReceiptRequest.Line(0, firstItem, 1))));
        StockReceiptResponse.Created secondReceipt = receipts.create(secondStore.login().principal(), secondStore.storeId(), null,
                new StockReceiptRequest.Create(Instant.parse("2026-12-14T01:00:00Z"),
                        List.of(new StockReceiptRequest.Line(0, secondItem, 1))));
        long firstLine = receiptLineId(firstReceipt.id(), firstItem);
        long secondLine = receiptLineId(secondReceipt.id(), secondItem);
        enableHeaderOnly(firstStore, secondStore);

        runAtNotificationSaveBarrier(
                () -> revisions.correctReceiptLine(firstStore.login().principal(), firstStore.storeId(),
                        firstReceipt.id(), firstLine, new StockRevisionRequest.ReceiptCorrection(2, "수량 정정")),
                () -> revisions.correctReceiptLine(secondStore.login().principal(), secondStore.storeId(),
                        secondReceipt.id(), secondLine, new StockRevisionRequest.ReceiptCorrection(2, "수량 정정")));

        assertConcurrentAlertResult(firstStore, firstItem, 6, 3, "STOCK_EXCESS");
        assertConcurrentAlertResult(secondStore, secondItem, 6, 3, "STOCK_EXCESS");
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

    /** 실사 ID, 현재고, 수량 차이와 작업자가 같은 기록을 가리키는지 확인한다. */
    @Test
    void createsStocktakeAndLinksItsAdjustmentAndActor() throws Exception {
        StoreFixture store = createStore();
        long item = createItem(store);
        initialStock(store, item, 5).andExpect(status().isCreated());
        long owner = store.login().principal().accountId();
        grantEntitlement(owner);

        long id = createdId(postStocktake(store, store.authorization(), item, 3, 1)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.data.stock.itemId").value(is(item), Long.class))
                .andExpect(jsonPath("$.data.stock.quantity").value(3))
                .andExpect(jsonPath("$.data.stock.version").value(2)));

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM stocktake t
                JOIN stock_movement m ON m.stocktake_id = t.id
                JOIN stock_balance b ON b.id = t.stock_balance_id AND b.id = m.stock_balance_id
                WHERE t.id = ? AND b.store_id = ? AND b.item_id = ?
                  AND t.counted_quantity = 3 AND t.expected_version = 1
                  AND m.movement_type = 'STOCKTAKE_ADJUSTMENT' AND m.balance_version = 2
                  AND m.quantity_before = 5 AND m.quantity_delta = -2 AND m.quantity_after = 3
                  AND t.counted_at = m.occurred_at
                  AND t.actor_type = 'OWNER' AND m.actor_type = 'OWNER'
                  AND t.actor_owner_id = ? AND m.actor_owner_id = t.actor_owner_id
                  AND t.actor_staff_id IS NULL AND m.actor_staff_id IS NULL
                """, Long.class, id, store.storeId(), item, owner)).isEqualTo(1);
        assertThat(stocktakeCount(item)).isEqualTo(1);
        assertThat(movementCount(item)).isEqualTo(2);

        mvc.perform(get(stocktakes(store)).header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(is(id), Long.class))
                .andExpect(jsonPath("$.data.items[0].countedQuantity").value(3))
                .andExpect(jsonPath("$.data.items[0].expectedVersion").value(1));
    }

    /** 출고 후 기존 버전은 실패하고, 재조회한 버전으로 실물 0개를 저장할 수 있다. */
    @Test
    void rejectsStaleStocktakeAndAcceptsRecountWithTheVersionFromMovementHistory() throws Exception {
        StoreFixture store = createStore();
        long item = createItem(store);
        initialStock(store, item, 5).andExpect(status().isCreated());
        grantEntitlement(store.login().principal().accountId());
        String auth = store.authorization();

        ResultActions initial = mvc.perform(get(items(store) + "/{id}/stock", item).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(1));
        long originalVersion = json.readTree(initial.andReturn().getResponse().getContentAsByteArray())
                .get("data").get("version").asLong();
        postDeduction(store, "issues", auth, item, ",\"quantity\":1")
                .andExpect(status().isCreated());

        postStocktake(store, auth, item, 3, originalVersion)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STOCKTAKE_STALE"));
        assertThat(balanceValue(item, "quantity")).isEqualTo(4);
        assertThat(balanceValue(item, "version")).isEqualTo(2);
        assertThat(stocktakeCount(item)).isZero();
        assertThat(movementCount(item)).isEqualTo(2);

        // 화면과 동일하게 실사 시작 버전 이후의 변동과 최신 현재고를 함께 조회한다.
        ResultActions changesSinceStart = mvc.perform(get(items(store) + "/{id}/stock/movements", item)
                        .header(HttpHeaders.AUTHORIZATION, auth).param("afterVersion", Long.toString(originalVersion)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stock.quantity").value(4))
                .andExpect(jsonPath("$.data.stock.version").value(2))
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].type").value("CONSUMPTION_ISSUE"))
                .andExpect(jsonPath("$.data.items[0].quantityDelta").value(-1));
        long latestVersion = json.readTree(changesSinceStart.andReturn().getResponse().getContentAsByteArray())
                .get("data").get("stock").get("version").asLong();
        postStocktake(store, auth, item, 0, latestVersion)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.stock.quantity").value(0))
                .andExpect(jsonPath("$.data.stock.version").value(3));
        assertThat(stocktakeCount(item)).isEqualTo(1);
        assertThat(movementCount(item)).isEqualTo(3);
    }

    /** 소속 점원의 실사 입력을 허용하고 조회, 타 점포 입력, 만료 후 입력을 차단한다. */
    @Test
    void scopesStocktakeWritesAndAllowsOnlyTheOwningOwnerToReadHistory() throws Exception {
        StoreFixture store = createStore();
        StoreFixture foreign = createStore();
        long owner = store.login().principal().accountId();
        long item = createItem(store);
        long foreignItem = createItem(foreign);
        long staff = createStaff(owner, store.storeId());
        String staffAuth = authorization(startLogin(staff, AccountRole.STAFF));

        postStocktake(store, store.authorization(), item, 0, 0)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        grantEntitlement(owner);
        postStocktake(foreign, staffAuth, foreignItem, 0, 0).andExpect(status().isNotFound());
        postStocktake(store, staffAuth, foreignItem, 0, 0).andExpect(status().isNotFound());
        long id = createdId(postStocktake(store, staffAuth, item, 0, 0).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.stock.quantity").value(0))
                .andExpect(jsonPath("$.data.stock.version").value(1)));

        // 수량 차이가 0이어도 실사·변동 이력에 실제 점원과 시작 버전을 남긴다.
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM stocktake t JOIN stock_movement m ON m.stocktake_id = t.id
                WHERE t.id = ? AND t.actor_staff_id = ? AND m.actor_staff_id = t.actor_staff_id
                  AND t.actor_type = 'STAFF' AND m.actor_type = 'STAFF'
                  AND t.actor_owner_id IS NULL AND m.actor_owner_id IS NULL
                  AND t.expected_version = 0 AND m.quantity_delta = 0
                """, Long.class, id, staff)).isEqualTo(1);
        mvc.perform(get(stocktakes(store)).header(HttpHeaders.AUTHORIZATION, staffAuth))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(get(stocktakes(store)).header(HttpHeaders.AUTHORIZATION, foreign.authorization()))
                .andExpect(status().isNotFound());

        jdbc.update("UPDATE entitlement SET expires_at = UTC_TIMESTAMP(6) - INTERVAL 1 SECOND WHERE owner_id = ?", owner);
        postStocktake(store, staffAuth, item, 1, 1)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        mvc.perform(get(stocktakes(store)).header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
        assertThat(balanceValue(item, "version")).isEqualTo(1);
        assertThat(stocktakeCount(foreignItem)).isZero();
    }

    /** 한국 업무일 양쪽 경계, 동일 시각의 ID 정렬, 품목 필터와 윤년을 확인한다. */
    @Test
    void filtersAndPagesStocktakeHistoryOnAKoreanLeapDay() throws Exception {
        StoreFixture store = createStore();
        long item = createItem(store);
        long other = createReceiptItem(store, "다른 품목");
        recordStocktakeAt(store, item, 0, "2024-02-28T14:59:59.999999Z");
        long first = recordStocktakeAt(store, item, 1, "2024-02-28T15:00:00Z");
        long second = recordStocktakeAt(store, item, 2, "2024-02-28T15:00:00Z");
        recordStocktakeAt(store, other, 0, "2024-02-29T14:59:59.999999Z");
        recordStocktakeAt(store, item, 3, "2024-02-29T15:00:00Z");

        for (int page = 0; page <= 2; page++) {
            ResultActions result = mvc.perform(get(stocktakes(store)).header(HttpHeaders.AUTHORIZATION, store.authorization())
                            .param("fromDate", "2024-02-29").param("toDate", "2024-02-29")
                            .param("itemId", Long.toString(item)).param("size", "1")
                            .param("page", Integer.toString(page)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(2));
            if (page == 2) {
                result.andExpect(jsonPath("$.data.items").isEmpty());
            } else {
                result.andExpect(jsonPath("$.data.items[0].id").value(is(page == 0 ? second : first), Long.class));
            }
        }
        mvc.perform(get(stocktakes(store)).header(HttpHeaders.AUTHORIZATION, store.authorization())
                        .param("fromDate", "2024-02-29").param("toDate", "2024-02-29"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(3));
        mvc.perform(get(stocktakes(store)).header(HttpHeaders.AUTHORIZATION, store.authorization())
                        .param("fromDate", "2026-02-29"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    /** 입력 형식과 업무 입력 오류를 구분하고 잘못된 실사 기록을 저장하지 않는다. */
    @Test
    void rejectsInvalidStocktakeQuantityAndVersionWithoutChangingStock() throws Exception {
        StoreFixture store = createStore();
        long item = createItem(store);
        grantEntitlement(store.login().principal().accountId());
        String auth = store.authorization();

        postStocktake(store, auth, item, -1, 0)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("countedQuantity"))
                .andExpect(jsonPath("$.errors[0].code").value("OUT_OF_RANGE"));
        postStocktake(store, auth, item, 1, -1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("expectedVersion"))
                .andExpect(jsonPath("$.errors[0].code").value("OUT_OF_RANGE"));
        mvc.perform(post(stocktakes(store)).header(HttpHeaders.AUTHORIZATION, auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemId\":" + item + ",\"countedQuantity\":1.5,\"expectedVersion\":0}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(get(stocktakes(store)).header(HttpHeaders.AUTHORIZATION, auth)
                        .param("fromDate", "2026-12-09").param("toDate", "2026-12-08"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        assertThat(balanceValue(item, "quantity")).isZero();
        assertThat(balanceValue(item, "version")).isZero();
        assertThat(stocktakeCount(item)).isZero();
        assertThat(movementCount(item)).isZero();
    }

    private ResultActions postStocktake(StoreFixture store, String auth, long item, long quantity, long version)
            throws Exception {
        return mvc.perform(post(stocktakes(store)).header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"itemId":%d,"countedQuantity":%d,"expectedVersion":%d}
                        """.formatted(item, quantity, version)));
    }

    private static String stocktakes(StoreFixture store) {
        return "/api/stores/" + store.storeId() + "/stocktakes";
    }

    private long stocktakeCount(long item) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM stocktake t JOIN stock_balance b ON b.id = t.stock_balance_id
                WHERE b.item_id = ?
                """, Long.class, item);
    }

    /** 테스트가 실행된 날짜와 무관하게 이력의 한국 업무일 경계를 준비한다. */
    private long recordStocktakeAt(StoreFixture store, long item, long version, String countedAt) {
        return transaction.execute(status -> changes.applyStocktake(store.login().principal(),
                store.storeId(), item, version, 1, Instant.parse(countedAt)).getStocktake().getId());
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

    /** 품목 화면의 병렬 현재고 요청이 커넥션 풀을 모두 점유한 채 서로 대기하지 않는지 검증한다. */
    @Test
    void completesTwentyConcurrentStockReads() throws Exception {
        StoreFixture fixture = createStore();
        int requestCount = 20;
        CyclicBarrier start = new CyclicBarrier(requestCount);
        List<Callable<Void>> requests = new ArrayList<>();

        for (int i = 0; i < requestCount; i++) {
            long itemId = createReceiptItem(fixture, "동시 조회 품목 " + i);
            requests.add(() -> {
                start.await(10, TimeUnit.SECONDS);
                mvc.perform(get(items(fixture) + "/{itemId}/stock", itemId)
                                .header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.itemId").value(is(itemId), Long.class))
                        .andExpect(jsonPath("$.data.quantity").value(0));
                return null;
            });
        }

        try (ExecutorService workers = Executors.newFixedThreadPool(requestCount)) {
            for (Future<Void> result : workers.invokeAll(requests, 20, TimeUnit.SECONDS)) {
                result.get();
            }
        }
    }

    /** 권한·배정 회수와 계정 삭제가 커밋되면 기존 JWT의 업무 API 접근에 반영된다. */
    @Test
    void staffRevocationsAndDeletionPreserveBusinessApiResponses() throws Exception {
        StoreFixture fixture = createStore();
        long itemId = createItem(fixture);
        long ownerId = fixture.login().principal().accountId();
        grantEntitlement(ownerId);
        long staffId = createStaff(ownerId, fixture.storeId());
        String staffAuthorization = authorization(startLogin(staffId, AccountRole.STAFF));
        String itemList = items(fixture);
        String item = itemList + "/" + itemId;
        List<String> paths = List.of(itemList, item, item + "/stock", item + "/stock/movements?afterVersion=0");
        String dashboard = "/api/stores/" + fixture.storeId() + "/dashboard";

        changeStaffPermissions(fixture, staffId, true, false).andExpect(status().isOk());
        mvc.perform(get(dashboard).header(HttpHeaders.AUTHORIZATION, staffAuthorization))
                .andExpect(status().isOk());
        changeStaffPermissions(fixture, staffId, false, false).andExpect(status().isOk());
        mvc.perform(get(dashboard).header(HttpHeaders.AUTHORIZATION, staffAuthorization))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        for (String path : paths) {
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, staffAuthorization))
                    .andExpect(status().isOk());
        }

        mvc.perform(delete("/api/staff/{staffId}/assignment", staffId)
                        .header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isNoContent());

        for (String path : paths) {
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, staffAuthorization))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        }

        mvc.perform(delete("/api/staff/{staffId}", staffId)
                        .header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isNoContent());

        for (String path : paths) {
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, staffAuthorization))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
        mvc.perform(get(dashboard).header(HttpHeaders.AUTHORIZATION, staffAuthorization))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    /** 만료·환불이 커밋돼도 소유 점주의 조회는 유지되고 점원의 조회와 양쪽의 운영 쓰기는 거절된다. */
    @ParameterizedTest(name = "환불 확정 여부: {0}")
    @ValueSource(booleans = {false, true})
    void expiredOrRefundedEntitlementPreservesBusinessApiResponses(boolean refunded) throws Exception {
        StoreFixture fixture = createStore();
        long ownerId = fixture.login().principal().accountId();
        grantEntitlement(ownerId);
        long itemId = createItem(fixture);
        long staffId = createStaff(ownerId, fixture.storeId());
        String staffAuth = authorization(startLogin(staffId, AccountRole.STAFF));
        String list = items(fixture);
        String item = list + "/" + itemId;
        List<String> readPaths = List.of(list, item, item + "/stock", item + "/stock/movements?afterVersion=0");
        String receivedAt = clock.instant().toString();
        String receiptLine = receiptInput(itemId, 2);

        postReceipt(fixture, staffAuth, receivedAt, receiptLine).andExpect(status().isCreated());
        for (String path : readPaths) {
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, staffAuth)).andExpect(status().isOk());
        }

        Instant now = clock.instant();
        expireOrRefundEntitlement(ownerId, refunded, now);

        for (String path : readPaths) {
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization())).andExpect(status().isOk());
            mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, staffAuth))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
        for (String auth : List.of(fixture.authorization(), staffAuth)) {
            postReceipt(fixture, auth, receivedAt, receiptLine)
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        }
        String closure = closurePath(fixture, now.atZone(ZoneId.of("Asia/Seoul")).toLocalDate());
        String seasons = "/api/stores/" + fixture.storeId() + "/settings/seasons";
        String reorder = item + "/reorder-settings";
        saveClosure(fixture, closure, true)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        saveSeasons(fixture, seasons, "{\"seasons\":[]}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        saveReorderSettings(fixture, reorder, reorderRequest())
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        assertThat(balanceValue(itemId, "quantity")).isEqualTo(2);
        assertThat(movementCount(itemId)).isEqualTo(1);
        assertThat(settingCount(itemId)).isZero();
    }

    private ResultActions changeStaffPermissions(StoreFixture fixture, long staffId, boolean dashboard, boolean correction)
            throws Exception {
        return mvc.perform(put("/api/staff/{staffId}/permissions", staffId)
                .header(HttpHeaders.AUTHORIZATION, fixture.authorization())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"canViewDashboard":%s,"canCorrectReceipt":%s}
                        """.formatted(dashboard, correction)));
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

    /** 마감·해제·재마감은 업무일 상태만 바꾸며 기존 소비 출고 이력을 유지한다. */
    @Test
    void closesReopensAndReclosesWithoutChangingConsumption() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        initialStock(fixture, item, 5).andExpect(status().isCreated());
        grantEntitlement(fixture.login().principal().accountId());
        long movementId = transaction.execute(status ->
                changes.apply(fixture.login().principal(), fixture.storeId(), item,
                        MovementType.CONSUMPTION_ISSUE, -2, Instant.now(), StockMovement.Source.none()).getId());
        LocalDate businessDate = LocalDate.now(ZoneId.of("Asia/Seoul"));
        String path = closurePath(fixture, businessDate);

        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.closed").value(false))
                .andExpect(jsonPath("$.data.closedAt").isEmpty());

        String first = saveClosure(fixture, path, true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.closed").value(true))
                .andExpect(jsonPath("$.data.closedAt").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String firstClosedAt = json.readTree(first).path("data").path("closedAt").asText();
        saveClosure(fixture, path, true).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.closedAt").value(firstClosedAt));
        saveClosure(fixture, path, false).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.closed").value(false))
                .andExpect(jsonPath("$.data.closedAt").isEmpty());
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.closed").value(false));
        saveClosure(fixture, path, true).andExpect(status().isOk());
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.closed").value(true))
                .andExpect(jsonPath("$.data.closedAt").isNotEmpty());

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM store_usage_day WHERE store_id = ? AND business_date = ?
                """, Long.class, fixture.storeId(), businessDate)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT quantity_delta FROM stock_movement
                WHERE id = ? AND movement_type = 'CONSUMPTION_ISSUE'
                """, Long.class, movementId)).isEqualTo(-2);
        assertThat(balanceValue(item, "quantity")).isEqualTo(3);
    }

    /** 이용권과 소유권을 적용하고 등록일 이전 및 미래 업무일을 거절한다. */
    @Test
    void rejectsUnauthorizedClosureChangesAndOutOfRangeDates() throws Exception {
        StoreFixture fixture = createStore();
        StoreFixture foreign = createStore();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Seoul"));
        String path = closurePath(fixture, today);

        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk());
        saveClosure(fixture, path, true).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        saveClosure(foreign, path, true).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        for (LocalDate invalidDate : List.of(today.minusDays(2), today.plusDays(1))) {
            mvc.perform(get(closurePath(fixture, invalidDate))
                            .header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("businessDate"));
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM store_usage_day WHERE store_id = ?",
                Long.class, fixture.storeId())).isZero();
    }

    private ResultActions saveClosure(StoreFixture actor, String path, boolean closed) throws Exception {
        return mvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, actor.authorization())
                .contentType(MediaType.APPLICATION_JSON).content(("{\"closed\":%s}").formatted(closed)));
    }

    private static String closurePath(StoreFixture fixture, LocalDate businessDate) {
        return "/api/stores/" + fixture.storeId() + "/usage-days/" + businessDate + "/closure";
    }

    /** 마감과 시즌은 점포를, 발주 추천 설정은 품목을 먼저 잠근 뒤 이용권을 확인한다. */
    @Test
    void ownerSettingsPreserveLockAndEntitlementQueryOrder() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        grantEntitlement(fixture.login().principal().accountId());
        String closure = closurePath(fixture, LocalDate.now(ZoneId.of("Asia/Seoul")));
        String seasons = "/api/stores/" + fixture.storeId() + "/settings/seasons";
        String reorder = items(fixture) + "/" + item + "/reorder-settings";
        List<String> statements = new ArrayList<>();

        AccessOrderInspector.STATEMENTS.set(statements);
        try {
            saveClosure(fixture, closure, true).andExpect(status().isOk());
            assertThat(statements).satisfiesExactly(
                    sql -> assertThat(sql).contains(" from store ", " for update"),
                    sql -> assertThat(sql).contains(" from entitlement ").doesNotContain(" for update"));
            statements.clear();

            saveSeasons(fixture, seasons, "{\"seasons\":[]}").andExpect(status().isOk());
            assertThat(statements).satisfiesExactly(
                    sql -> assertThat(sql).contains(" from store ", " for update"),
                    sql -> assertThat(sql).contains(" from entitlement ").doesNotContain(" for update"));
            statements.clear();

            saveReorderSettings(fixture, reorder, reorderRequest()).andExpect(status().isOk());
            assertThat(statements).satisfiesExactly(
                    sql -> assertThat(sql).contains(" from item ", " for update"),
                    sql -> assertThat(sql).contains(" from entitlement ").doesNotContain(" for update"),
                    sql -> assertThat(sql).contains(" from item_reorder_setting ", " for update"));
        } finally {
            AccessOrderInspector.STATEMENTS.remove();
        }
    }

    /** 점원 역할과 타 점주의 점포 범위를 이용권보다 먼저 확인한다. */
    @Test
    void ownerSettingsPreserveRoleAndStoreScopeErrors() throws Exception {
        StoreFixture fixture = createStore();
        StoreFixture foreign = createStore();
        long item = createItem(fixture);
        long member = createStaff(fixture.login().principal().accountId(), fixture.storeId());
        String staff = authorization(startLogin(member, AccountRole.STAFF));
        record SettingsRequest(String path, String body) {}
        List<SettingsRequest> requests = List.of(
                new SettingsRequest(closurePath(fixture, LocalDate.now(ZoneId.of("Asia/Seoul"))), "{\"closed\":true}"),
                new SettingsRequest("/api/stores/" + fixture.storeId() + "/settings/seasons", "{\"seasons\":[]}"),
                new SettingsRequest(items(fixture) + "/" + item + "/reorder-settings", reorderRequest().toString()));

        for (SettingsRequest request : requests) {
            mvc.perform(put(request.path()).header(HttpHeaders.AUTHORIZATION, staff)
                            .contentType(MediaType.APPLICATION_JSON).content(request.body()))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
            mvc.perform(put(request.path()).header(HttpHeaders.AUTHORIZATION, foreign.authorization())
                            .contentType(MediaType.APPLICATION_JSON).content(request.body()))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        }
    }

    /** 연말을 넘는 시즌의 경계 중첩을 거절하고 기존 목록을 유지한다. */
    @Test
    void replacesWholeSeasonListAndRejectsOverlapsWithoutLosingPreviousSettings() throws Exception {
        StoreFixture fixture = createStore();
        grantEntitlement(fixture.login().principal().accountId());
        String path = "/api/stores/" + fixture.storeId() + "/settings/seasons";

        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.seasons").isEmpty());
        saveSeasons(fixture, path, """
                {"seasons":[
                    {"name":"겨울","startMonth":12,"startDay":1,"endMonth":2,"endDay":28},
                    {"name":"여름","startMonth":6,"startDay":1,"endMonth":8,"endDay":31}
                ]}
                """).andExpect(status().isOk()).andExpect(jsonPath("$.data.seasons.length()").value(2));

        saveSeasons(fixture, path, """
                {"seasons":[
                    {"name":"새 겨울","startMonth":12,"startDay":1,"endMonth":2,"endDay":28},
                    {"name":"이른 봄","startMonth":2,"startDay":28,"endMonth":5,"endDay":31}
                ]}
                """).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].code").value("INVALID_VALUE"));
        saveSeasons(fixture, path, """
                {"seasons":[{"name":"잘못된 날짜","startMonth":2,"startDay":30,"endMonth":3,"endDay":31}]}
                """).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        saveSeasons(fixture, path, """
                {"seasons":[{"name":"정수가 아닌 월","startMonth":2.5,"startDay":1,"endMonth":3,"endDay":31}]}
                """).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.seasons.length()").value(2))
                .andExpect(jsonPath("$.data.seasons[0].name").value("겨울"))
                .andExpect(jsonPath("$.data.seasons[1].name").value("여름"));

        saveSeasons(fixture, path, """
                {"seasons":[{"name":"봄","startMonth":3,"startDay":1,"endMonth":5,"endDay":31}]}
                """).andExpect(status().isOk()).andExpect(jsonPath("$.data.seasons.length()").value(1));
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.seasons.length()").value(1))
                .andExpect(jsonPath("$.data.seasons[0].name").value("봄"));
    }

    /** 시즌 이름이 문자열이 아니면 목록 전체를 거절하고 기존 설정을 유지한다. */
    @ParameterizedTest
    @ValueSource(strings = {"123", "true"})
    void rejectsNonStringSeasonNamesWithoutReplacingExistingSeasons(String nameToken) throws Exception {
        StoreFixture fixture = createStore();
        grantEntitlement(fixture.login().principal().accountId());
        String path = "/api/stores/" + fixture.storeId() + "/settings/seasons";
        saveSeasons(fixture, path, """
                {"seasons":[{"name":"기존 여름","startMonth":6,"startDay":1,"endMonth":8,"endDay":31}]}
                """).andExpect(status().isOk());

        // 잘못된 이름 앞에 유효한 행을 넣어도 목록 일부가 먼저 반영되지 않아야 한다.
        ResultActions invalid = saveSeasons(fixture, path, """
                {"seasons":[
                    {"name":"가을","startMonth":9,"startDay":1,"endMonth":11,"endDay":30},
                    {"name":%s,"startMonth":3,"startDay":1,"endMonth":5,"endDay":31}
                ]}
                """.formatted(nameToken));
        ResultActions current = mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization()));

        assertAll(
                () -> invalid.andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("INVALID_REQUEST")),
                () -> current.andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.seasons.length()").value(1))
                        .andExpect(jsonPath("$.data.seasons[0].name").value("기존 여름"))
                        .andExpect(jsonPath("$.data.seasons[0].startMonth").value(6))
                        .andExpect(jsonPath("$.data.seasons[0].startDay").value(1))
                        .andExpect(jsonPath("$.data.seasons[0].endMonth").value(8))
                        .andExpect(jsonPath("$.data.seasons[0].endDay").value(31)));
    }

    /** JSON 문자열은 숫자 모양이어도 허용하며 이름의 길이와 필수값 제약은 유지한다. */
    @Test
    void acceptsStringSeasonNamesAndPreservesNameValidation() throws Exception {
        StoreFixture fixture = createStore();
        grantEntitlement(fixture.login().principal().accountId());
        String path = "/api/stores/" + fixture.storeId() + "/settings/seasons";
        String request = """
                {"seasons":[{"name":%s,"startMonth":3,"startDay":1,"endMonth":5,"endDay":31}]}
                """;

        saveSeasons(fixture, path, request.formatted("\"123\""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.seasons[0].name").value("123"));
        String longestAllowed = "가".repeat(50);
        saveSeasons(fixture, path, request.formatted(json.writeValueAsString(longestAllowed)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.seasons[0].name").value(longestAllowed));
        saveSeasons(fixture, path, request.formatted(json.writeValueAsString(longestAllowed + "가")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("seasons[0].name"))
                .andExpect(jsonPath("$.errors[0].code").value("OUT_OF_RANGE"));
        for (String missingValue : List.of("\"   \"", "null")) {
            saveSeasons(fixture, path, request.formatted(missingValue))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("seasons[0].name"))
                    .andExpect(jsonPath("$.errors[0].code").value("REQUIRED"));
        }
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.seasons[0].name").value(longestAllowed));
    }

    /** 첫 결제 전에는 조회만 가능하고, 다른 점주는 조회하거나 교체할 수 없다. */
    @Test
    void scopesSeasonReadsAndRequiresActiveEntitlementToReplace() throws Exception {
        StoreFixture fixture = createStore();
        StoreFixture foreign = createStore();
        String path = "/api/stores/" + fixture.storeId() + "/settings/seasons";
        String empty = "{\"seasons\":[]}";

        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.seasons").isEmpty());
        saveSeasons(fixture, path, empty).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));

        grantEntitlement(foreign.login().principal().accountId());
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, foreign.authorization()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        saveSeasons(foreign, path, empty).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM store_season WHERE store_id = ?",
                Long.class, fixture.storeId())).isZero();
    }

    private ResultActions saveSeasons(StoreFixture actor, String path, String body) throws Exception {
        return mvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, actor.authorization())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    /** 처음 조회는 중기 보관 기본값을 반환하며, 첫 저장 전에는 설정 행을 만들지 않는다. */
    @Test
    void readsInitialReorderSettingsAndPersistsCustomValuesBeforeFirstPayment() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        String path = items(fixture) + "/" + item + "/reorder-settings";

        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lookbackDays").value(28))
                .andExpect(jsonPath("$.data.coverageDays").value(7))
                .andExpect(jsonPath("$.data.leadTimeDays").isEmpty())
                .andExpect(jsonPath("$.data.shelfLifeDays").isEmpty())
                .andExpect(jsonPath("$.data.forecastBasis").value("DAILY_AVERAGE"))
                .andExpect(jsonPath("$.data.safetyStockBasis").value("DAILY_CONSUMPTION_PERCENT"))
                .andExpect(jsonPath("$.data.safetyStockRate").value(0.4))
                .andExpect(jsonPath("$.data.minimumOrderQuantity").value(1))
                .andExpect(jsonPath("$.data.orderMultiple").value(1));
        assertThat(settingCount(item)).isZero();

        saveReorderSettings(fixture, path, reorderRequest()).andExpect(status().isOk());
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lookbackDays").value(56))
                .andExpect(jsonPath("$.data.coverageDays").value(21))
                .andExpect(jsonPath("$.data.leadTimeDays").isEmpty())
                .andExpect(jsonPath("$.data.shelfLifeDays").isEmpty())
                .andExpect(jsonPath("$.data.forecastBasis").value("MONTHLY_AVERAGE"))
                .andExpect(jsonPath("$.data.safetyStockBasis").value("DAILY_CONSUMPTION_PERCENT"))
                .andExpect(jsonPath("$.data.safetyStockRate").value(0.5))
                .andExpect(jsonPath("$.data.minimumOrderQuantity").value(10))
                .andExpect(jsonPath("$.data.orderMultiple").value(5));
        assertThat(settingCount(item)).isEqualTo(1);
    }

    /** 정수, 비율 및 필수 nullable 값의 계약 위반이 저장된 설정을 바꾸지 않는지 확인한다. */
    @Test
    void rejectsInvalidReorderSettingsWithoutChangingPersistedValues() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        String path = items(fixture) + "/" + item + "/reorder-settings";
        saveReorderSettings(fixture, path, reorderRequest()).andExpect(status().isOk());

        ObjectNode invalidQuantity = reorderRequest().put("minimumOrderQuantity", 0);
        saveReorderSettings(fixture, path, invalidQuantity).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("minimumOrderQuantity"))
                .andExpect(jsonPath("$.errors[0].code").value("OUT_OF_RANGE"));

        ObjectNode invalidRate = reorderRequest().put("safetyStockRate", new BigDecimal("0.12345"));
        saveReorderSettings(fixture, path, invalidRate).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("safetyStockRate"))
                .andExpect(jsonPath("$.errors[0].code").value("INVALID_VALUE"));

        ObjectNode missingShelfLife = reorderRequest();
        missingShelfLife.remove("shelfLifeDays");
        saveReorderSettings(fixture, path, missingShelfLife).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("shelfLifeDays"))
                .andExpect(jsonPath("$.errors[0].code").value("REQUIRED"));

        ObjectNode missingLeadTime = reorderRequest()
                .put("safetyStockBasis", "LEAD_TIME_CONSUMPTION_PERCENT");
        saveReorderSettings(fixture, path, missingLeadTime).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("leadTimeDays"))
                .andExpect(jsonPath("$.errors[0].code").value("REQUIRED"));

        ObjectNode fractionalCoverage = reorderRequest().put("coverageDays", new BigDecimal("21.5"));
        saveReorderSettings(fixture, path, fractionalCoverage).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.coverageDays").value(21))
                .andExpect(jsonPath("$.data.leadTimeDays").isEmpty())
                .andExpect(jsonPath("$.data.shelfLifeDays").isEmpty())
                .andExpect(jsonPath("$.data.safetyStockBasis").value("DAILY_CONSUMPTION_PERCENT"))
                .andExpect(jsonPath("$.data.safetyStockRate").value(0.5))
                .andExpect(jsonPath("$.data.minimumOrderQuantity").value(10));
        assertThat(settingCount(item)).isEqualTo(1);
    }

    /** 다른 점포·품목은 숨기고 이용권이 만료된 점주의 설정 변경은 거절한다. */
    @Test
    void rejectsForeignItemsAndExpiredEntitlementWhenSavingReorderSettings() throws Exception {
        StoreFixture fixture = createStore();
        StoreFixture foreign = createStore();
        long item = createItem(fixture);
        String path = items(fixture) + "/" + item + "/reorder-settings";
        String wrongStorePath = items(foreign) + "/" + item + "/reorder-settings";
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, foreign.authorization()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        saveReorderSettings(foreign, wrongStorePath, reorderRequest()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        assertThat(settingCount(item)).isZero();

        long ownerId = fixture.login().principal().accountId();
        grantEntitlement(ownerId);
        saveReorderSettings(fixture, path, reorderRequest()).andExpect(status().isOk());
        // 애플리케이션이 판정에 사용하는 시계로 만료 구간을 구성한다.
        LocalDateTime nowUtc = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        assertThat(jdbc.update("UPDATE entitlement SET starts_at = ?, expires_at = ? WHERE owner_id = ?",
                nowUtc.minusDays(2), nowUtc.minusHours(1), ownerId)).isEqualTo(1);
        assertThat(entitlements.hasActiveUnrefundedEntitlement(ownerId, nowUtc)).isFalse();

        saveReorderSettings(fixture, path, reorderRequest().put("coverageDays", 22))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        saveReorderSettings(fixture, items(fixture) + "/" + Long.MAX_VALUE + "/reorder-settings", reorderRequest())
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.coverageDays").value(21));
    }

    /** 먼저 읽은 트랜잭션도 다른 트랜잭션이 만든 설정 행을 잠금 이후 수정한다. */
    @Test
    void updatesTheRowCommittedAfterTheTransactionSnapshot() throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        AccountPrincipal principal = fixture.login().principal();
        Settings first = new Settings((short) 56, (short) 21, null, null, ForecastBasis.MONTHLY_AVERAGE,
                SafetyStockBasis.DAILY_CONSUMPTION_PERCENT, new BigDecimal("0.50"), 10, 5);
        Settings second = new Settings((short) 56, (short) 22, null, null, ForecastBasis.MONTHLY_AVERAGE,
                SafetyStockBasis.DAILY_CONSUMPTION_PERCENT, new BigDecimal("0.55"), 10, 5);
        TransactionTemplate repeatableRead = new TransactionTemplate(transactionManager);
        repeatableRead.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);

        repeatableRead.executeWithoutResult(status -> {
            // 두 번째 요청의 읽기 스냅샷을 먼저 만들고 첫 설정 저장을 별도 트랜잭션에서 커밋한다.
            assertThat(settingCount(item)).isZero();
            independentTransaction().executeWithoutResult(other ->
                    reorderSettings.save(principal, fixture.storeId(), item, first));
            reorderSettings.save(principal, fixture.storeId(), item, second);
        });

        assertThat(settingCount(item)).isEqualTo(1);
        assertThat(reorderSettings.get(principal, fixture.storeId(), item).coverageDays()).isEqualTo((short) 22);
    }

    /** 품목 잠금 대기 중 만료·환불이 커밋되면 API가 설정 변경을 거절한다. */
    @ParameterizedTest(name = "잠금 대기 중 환불 확정 여부: {0}")
    @ValueSource(booleans = {false, true})
    void reorderSettingsRejectEntitlementChangedWhileWaitingForItemLock(boolean refunded) throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        long ownerId = fixture.login().principal().accountId();
        grantEntitlement(ownerId);
        String path = items(fixture) + "/" + item + "/reorder-settings";
        saveReorderSettings(fixture, path, reorderRequest()).andExpect(status().isOk());
        CountDownLatch itemLocked = new CountDownLatch(1);
        CountDownLatch lockAttempted = new CountDownLatch(1);
        CountDownLatch releaseItem = new CountDownLatch(1);

        try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
            Future<?> itemLock = workers.submit(() -> transaction.executeWithoutResult(status -> {
                jdbc.queryForObject("SELECT id FROM item WHERE id = ? FOR UPDATE", Long.class, item);
                itemLocked.countDown();
                awaitReorderLock(releaseItem);
            }));
            Future<?> save = workers.submit(() -> {
                awaitReorderLock(itemLocked);
                AccessOrderInspector.BEFORE_ITEM_LOCK.set(lockAttempted::countDown);
                try {
                    saveReorderSettings(fixture, path, reorderRequest().put("coverageDays", 22))
                            .andExpect(status().isForbidden())
                            .andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
                } finally {
                    AccessOrderInspector.BEFORE_ITEM_LOCK.remove();
                }
                return null;
            });

            try {
                awaitReorderLock(lockAttempted);
                expireOrRefundEntitlement(ownerId, refunded, clock.instant());
            } finally {
                releaseItem.countDown();
            }
            itemLock.get(20, TimeUnit.SECONDS);
            save.get(20, TimeUnit.SECONDS);
        }

        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.coverageDays").value(21));
        assertThat(settingCount(item)).isEqualTo(1);
    }

    /** 모든 커넥션에 저장 요청이 걸려 있어도 같은 품목의 설정 저장을 순차적으로 완료한다. */
    @Test
    void concurrentReorderSettingsSavesCompleteWithAllPoolConnectionsInUse(
            @Autowired HikariDataSource dataSource) throws Exception {
        StoreFixture fixture = createStore();
        long item = createItem(fixture);
        grantEntitlement(fixture.login().principal().accountId());
        String path = items(fixture) + "/" + item + "/reorder-settings";
        int requestCount = dataSource.getMaximumPoolSize();
        CountDownLatch lockAttempts = new CountDownLatch(requestCount);
        List<Callable<Void>> requests = new ArrayList<>();

        for (int i = 0; i < requestCount; i++) {
            requests.add(() -> {
                AccessOrderInspector.BEFORE_ITEM_LOCK.set(() -> {
                    lockAttempts.countDown();
                    awaitReorderLock(lockAttempts);
                });
                try {
                    saveReorderSettings(fixture, path, reorderRequest()).andExpect(status().isOk());
                } finally {
                    AccessOrderInspector.BEFORE_ITEM_LOCK.remove();
                }
                return null;
            });
        }

        try (ExecutorService workers = Executors.newFixedThreadPool(requestCount)) {
            for (Future<Void> result : workers.invokeAll(requests, 20, TimeUnit.SECONDS)) {
                result.get();
            }
        }
        assertThat(settingCount(item)).isEqualTo(1);
    }

    private static void awaitReorderLock(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).as("추천 설정 품목 잠금 진행 신호").isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("추천 설정 품목 잠금 대기가 중단됐습니다.", interrupted);
        }
    }

    private void expireOrRefundEntitlement(long ownerId, boolean refunded, Instant now) {
        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        if (refunded) {
            long paymentId = jdbc.queryForObject("SELECT payment_id FROM entitlement WHERE owner_id = ?", Long.class, ownerId);
            String requestKey = UUID.randomUUID().toString();
            PaymentTransactions.PreparedRefund pending =
                    paymentTransactions.prepareRefund(ownerId, paymentId, requestKey, requestKey, nowUtc);
            paymentTransactions.resolveRefund(ownerId, paymentId, pending.refund().getId(), RefundStatus.SUCCEEDED,
                    "cancel-" + requestKey, nowUtc);
        } else {
            assertThat(jdbc.update("UPDATE entitlement SET expires_at = ? WHERE owner_id = ?", nowUtc, ownerId))
                    .isEqualTo(1);
        }
    }

    /** 같은 점주의 두 점포라도 경로의 점포와 품목이 일치해야 추천 설정에 접근할 수 있다. */
    @Test
    void rejectsMismatchedStoreAndItemForStoresOfTheSameOwner() throws Exception {
        StoreFixture first = createStore();
        StoreFixture second = createStore(first.login());
        long firstItem = createItem(first);
        long secondItem = createItem(second);
        String firstPath = items(first) + "/" + firstItem + "/reorder-settings";
        String secondPath = items(second) + "/" + secondItem + "/reorder-settings";
        String mismatchedPath = items(first) + "/" + secondItem + "/reorder-settings";
        saveReorderSettings(first, firstPath, reorderRequest()).andExpect(status().isOk());
        saveReorderSettings(first, secondPath, reorderRequest().put("coverageDays", 14))
                .andExpect(status().isOk());

        mvc.perform(get(mismatchedPath).header(HttpHeaders.AUTHORIZATION, first.authorization()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        saveReorderSettings(first, mismatchedPath, reorderRequest().put("coverageDays", 99))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        mvc.perform(get(firstPath).header(HttpHeaders.AUTHORIZATION, first.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.coverageDays").value(21));
        mvc.perform(get(secondPath).header(HttpHeaders.AUTHORIZATION, first.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.coverageDays").value(14));
    }

    /** 시즌 전체 교체는 같은 점주의 다른 점포에 저장된 목록을 보존한다. */
    @Test
    void replacesSeasonsOnlyForTheRequestedStoreOfTheSameOwner() throws Exception {
        StoreFixture first = createStore();
        StoreFixture second = createStore(first.login());
        grantEntitlement(first.login().principal().accountId());
        String firstPath = "/api/stores/" + first.storeId() + "/settings/seasons";
        String secondPath = "/api/stores/" + second.storeId() + "/settings/seasons";
        String spring = """
                {"seasons":[{"name":"봄","startMonth":3,"startDay":1,"endMonth":5,"endDay":31}]}
                """;
        String summer = """
                {"seasons":[{"name":"여름","startMonth":6,"startDay":1,"endMonth":8,"endDay":31}]}
                """;
        saveSeasons(first, firstPath, spring).andExpect(status().isOk());
        saveSeasons(first, secondPath, summer).andExpect(status().isOk());

        saveSeasons(first, firstPath, "{\"seasons\":[]}").andExpect(status().isOk());
        mvc.perform(get(firstPath).header(HttpHeaders.AUTHORIZATION, first.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.seasons").isEmpty());
        mvc.perform(get(secondPath).header(HttpHeaders.AUTHORIZATION, first.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.seasons.length()").value(1))
                .andExpect(jsonPath("$.data.seasons[0].name").value("여름"))
                .andExpect(jsonPath("$.data.seasons[0].startMonth").value(6))
                .andExpect(jsonPath("$.data.seasons[0].startDay").value(1))
                .andExpect(jsonPath("$.data.seasons[0].endMonth").value(8))
                .andExpect(jsonPath("$.data.seasons[0].endDay").value(31));
    }

    /** 동일한 한국 업무일에도 점포별 마감과 해제는 각각의 상태에만 반영된다. */
    @Test
    void keepsDailyClosureSeparateAcrossStoresOfTheSameOwner() throws Exception {
        StoreFixture first = createStore();
        StoreFixture second = createStore(first.login());
        grantEntitlement(first.login().principal().accountId());
        LocalDate businessDate = LocalDate.now(clock.withZone(ZoneId.of("Asia/Seoul")));
        String firstPath = closurePath(first, businessDate);
        String secondPath = closurePath(second, businessDate);

        saveClosure(first, firstPath, true).andExpect(status().isOk());
        mvc.perform(get(secondPath).header(HttpHeaders.AUTHORIZATION, first.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.closed").value(false))
                .andExpect(jsonPath("$.data.closedAt").isEmpty());

        String closedSecond = saveClosure(first, secondPath, true)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.closed").value(true))
                .andExpect(jsonPath("$.data.closedAt").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String secondClosedAt = json.readTree(closedSecond).path("data").path("closedAt").stringValue();
        saveClosure(first, firstPath, false).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.closed").value(false));
        mvc.perform(get(secondPath).header(HttpHeaders.AUTHORIZATION, first.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.closed").value(true))
                .andExpect(jsonPath("$.data.closedAt").value(secondClosedAt));
    }

    private ObjectNode reorderRequest() {
        return json.createObjectNode()
                .put("lookbackDays", 56)
                .put("coverageDays", 21)
                .putNull("leadTimeDays")
                .putNull("shelfLifeDays")
                .put("forecastBasis", "MONTHLY_AVERAGE")
                .put("safetyStockBasis", "DAILY_CONSUMPTION_PERCENT")
                .put("safetyStockRate", new BigDecimal("0.50"))
                .put("minimumOrderQuantity", 10)
                .put("orderMultiple", 5);
    }

    private ResultActions saveReorderSettings(StoreFixture actor, String path, ObjectNode body) throws Exception {
        return mvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, actor.authorization())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private long settingCount(long itemId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM item_reorder_setting WHERE item_id = ?",
                Long.class, itemId);
    }

    /** 실제 점포 등록의 기본값을 확인하고 첫 결제 전에도 두 채널을 독립적으로 저장한다. */
    @Test
    void createsDefaultStockAlertsAndUpdatesChannelsIndependentlyBeforeFirstPayment() throws Exception {
        StoreFixture fixture = createStore();
        byte[] created = mvc.perform(post("/api/stores").header(HttpHeaders.AUTHORIZATION, fixture.authorization())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"알림 설정 점포\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray();
        long storeId = json.readTree(created).path("data").path("id").longValue();
        String path = stockAlertsPath(storeId);

        expectStockAlerts(path, fixture, true, true, "09:00");
        saveStockAlerts(path, fixture.authorization(), stockAlertsRequest(false, true, "00:00"))
                .andExpect(status().isOk());
        expectStockAlerts(path, fixture, false, true, "00:00");
        saveStockAlerts(path, fixture.authorization(), stockAlertsRequest(true, false, "23:59"))
                .andExpect(status().isOk());
        expectStockAlerts(path, fixture, true, false, "23:59");
        expectStockAlerts(stockAlertsPath(fixture.storeId()), fixture, true, true, "09:00");
    }

    /** 시각 범위·형식과 JSON 타입 오류가 기존 채널 또는 시각을 바꾸지 않는지 확인한다. */
    @Test
    void rejectsInvalidStockAlertRequestsWithoutChangingStoredSettings() throws Exception {
        StoreFixture fixture = createStore();
        String path = stockAlertsPath(fixture.storeId());
        saveStockAlerts(path, fixture.authorization(), stockAlertsRequest(false, true, "16:45"))
                .andExpect(status().isOk());

        for (String invalidTime : List.of("24:00", "09:60", "9:00", "09:00:00")) {
            saveStockAlerts(path, fixture.authorization(), stockAlertsRequest(true, false, invalidTime))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("dailySendAt"))
                    .andExpect(jsonPath("$.errors[0].code").value("INVALID_FORMAT"));
        }
        ObjectNode stringFlag = stockAlertsRequest(true, false, "10:00").put("headerEnabled", "false");
        ObjectNode numericFlag = stockAlertsRequest(true, false, "10:00").put("emailEnabled", 1);
        ObjectNode numericTime = stockAlertsRequest(true, false, "10:00").put("dailySendAt", 900);
        for (ObjectNode invalidBody : List.of(stringFlag, numericFlag, numericTime)) {
            saveStockAlerts(path, fixture.authorization(), invalidBody).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        ObjectNode missingTime = stockAlertsRequest(true, false, "10:00");
        missingTime.remove("dailySendAt");
        saveStockAlerts(path, fixture.authorization(), missingTime).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("dailySendAt"))
                .andExpect(jsonPath("$.errors[0].code").value("REQUIRED"));

        expectStockAlerts(path, fixture, false, true, "16:45");
    }

    /** 같은 JSON 키가 반복되면 마지막 값이 유효하더라도 저장된 설정을 유지한다. */
    @ParameterizedTest
    @ValueSource(strings = {"headerEnabled", "emailEnabled", "dailySendAt"})
    void rejectsDuplicateStockAlertFieldsWithoutChangingStoredSettings(String duplicateField) throws Exception {
        StoreFixture fixture = createStore();
        String path = stockAlertsPath(fixture.storeId());
        saveStockAlerts(path, fixture.authorization(), stockAlertsRequest(false, true, "16:45"))
                .andExpect(status().isOk());

        // 객체 매퍼로 요청을 만들면 중복 키가 사라지므로 원문 JSON을 그대로 보낸다.
        String body = """
                {"%s":"ignored","headerEnabled":true,"emailEnabled":false,"dailySendAt":"10:00"}
                """.formatted(duplicateField);
        ResultActions invalid = mvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization())
                .contentType(MediaType.APPLICATION_JSON).content(body));

        assertAll(
                () -> invalid.andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("INVALID_REQUEST")),
                () -> expectStockAlerts(path, fixture, false, true, "16:45"));
    }

    /** 배정된 점원과 다른 점주의 접근을 막고, 이용권 만료 후에는 소유 점주의 읽기만 허용한다. */
    @Test
    void restrictsStockAlertAccessByRoleOwnershipAndEntitlement() throws Exception {
        StoreFixture fixture = createStore();
        StoreFixture foreign = createStore();
        long ownerId = fixture.login().principal().accountId();
        grantEntitlement(ownerId);
        grantEntitlement(foreign.login().principal().accountId());
        String staff = authorization(startLogin(createStaff(ownerId, fixture.storeId()), AccountRole.STAFF));
        String path = stockAlertsPath(fixture.storeId());
        ObjectNode update = stockAlertsRequest(false, false, "11:30");
        saveStockAlerts(path, fixture.authorization(), update).andExpect(status().isOk());

        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, foreign.authorization()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        saveStockAlerts(path, foreign.authorization(), stockAlertsRequest(true, true, "12:30"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, staff))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        saveStockAlerts(path, staff, stockAlertsRequest(true, true, "12:30"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        assertThat(jdbc.update("UPDATE entitlement SET starts_at = ?, expires_at = ? WHERE owner_id = ?",
                now.minusDays(2), now.minusHours(1), ownerId)).isEqualTo(1);
        saveStockAlerts(path, fixture.authorization(), stockAlertsRequest(true, true, "12:30"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        expectStockAlerts(path, fixture, false, false, "11:30");
    }

    /** 품목 API의 임계값과 기준 단위가 후속 알림이 읽는 품목 행과 일치한다. */
    @Test
    void keepsUpdatedItemThresholdsInTheInventoryBaseUnit() throws Exception {
        StoreFixture fixture = createStore();
        long itemId = createItem(fixture);
        String path = items(fixture) + "/" + itemId;
        ObjectNode thresholds = (ObjectNode) json.readTree(ITEM_JSON);
        thresholds.put("shortageThreshold", 12).put("overstockThreshold", 40);
        mvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization())
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(thresholds)))
                .andExpect(status().isOk());

        thresholds.put("shortageThreshold", 41);
        mvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization())
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(thresholds)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("shortageThreshold"));
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.baseUnit").value("G"))
                .andExpect(jsonPath("$.data.shortageThreshold").value(12))
                .andExpect(jsonPath("$.data.overstockThreshold").value(40));
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM item WHERE id = ? AND store_id = ?
                  AND base_unit = 'G' AND shortage_threshold = 12 AND overstock_threshold = 40
                """, Long.class, itemId, fixture.storeId())).isEqualTo(1);
    }

    private static String stockAlertsPath(long storeId) {
        return "/api/stores/" + storeId + "/settings/stock-alerts";
    }

    private ObjectNode stockAlertsRequest(boolean headerEnabled, boolean emailEnabled, String dailySendAt) {
        return json.createObjectNode().put("headerEnabled", headerEnabled)
                .put("emailEnabled", emailEnabled).put("dailySendAt", dailySendAt);
    }

    private ResultActions saveStockAlerts(String path, String authorization, ObjectNode body) throws Exception {
        return mvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    /** 판매를 한 번 차감하고 판매 시점 단가와 입력 금액을 각각 보존한다. */
    @Test
    void recordsOriginalSaleAmountAndDeductsTheQuantityOnce() throws Exception {
        StoreFixture store = createStore();
        long item = createSaleItem(store, "병 음료", 1200);
        initialStock(store, item, 5).andExpect(status().isCreated());
        grantEntitlement(store.login().principal().accountId());

        long sale = createdId(postDeduction(store, "sales", store.authorization(), item, ",\"quantity\":2")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.stock.quantity").value(3))
                .andExpect(jsonPath("$.data.stock.version").value(2)));
        long nullAmountSale = createdId(postDeduction(store, "sales", store.authorization(), item,
                ",\"quantity\":1,\"amount\":null").andExpect(status().isCreated()));
        long paidSale = createdId(postDeduction(store, "sales", store.authorization(), item,
                ",\"quantity\":1,\"amount\":1500").andExpect(status().isCreated()));

        mvc.perform(put(items(store) + "/{id}", item).header(HttpHeaders.AUTHORIZATION, store.authorization())
                        .contentType(MediaType.APPLICATION_JSON).content(saleItemBody("병 음료", 2000)))
                .andExpect(status().isOk());
        ResultActions first = getSale(store, sale).andExpect(status().isOk());
        first.andExpect(jsonPath("$.data.quantity").value(2))
                .andExpect(jsonPath("$.data.amount").value(0))
                .andExpect(jsonPath("$.data.effectiveAmount").value(0));
        getSale(store, nullAmountSale).andExpect(status().isOk()).andExpect(jsonPath("$.data.amount").value(0));
        getSale(store, paidSale).andExpect(status().isOk()).andExpect(jsonPath("$.data.amount").value(1500));
        assertThat(jdbc.queryForObject("SELECT sale_unit_price_snapshot FROM stock_movement WHERE id = ?",
                Long.class, paidSale)).isEqualTo(1200);
        assertThat(balanceValue(item, "quantity")).isEqualTo(1);
        assertThat(movementCount(item)).isEqualTo(4);
    }

    /** 소비와 폐기·분실을 각각 한 번 차감하고 유형을 별도로 기록한다. */
    @Test
    void recordsConsumptionAndLossAsDifferentMovementTypes() throws Exception {
        StoreFixture store = createStore();
        long item = createItem(store);
        initialStock(store, item, 6).andExpect(status().isCreated());
        grantEntitlement(store.login().principal().accountId());
        String auth = store.authorization();

        long consumption = createdId(postDeduction(store, "issues", auth, item, ",\"quantity\":4")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.stock.quantity").value(2)));
        long loss = createdId(postDeduction(store, "issues", auth, item, ",\"quantity\":1,\"loss\":true")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.stock.quantity").value(1)));
        assertThat(jdbc.queryForObject("SELECT movement_type FROM stock_movement WHERE id = ?",
                String.class, consumption)).isEqualTo("CONSUMPTION_ISSUE");
        assertThat(jdbc.queryForObject("SELECT movement_type FROM stock_movement WHERE id = ?",
                String.class, loss)).isEqualTo("OTHER_ISSUE");
        assertThat(balanceValue(item, "version")).isEqualTo(3);
        assertThat(movementCount(item)).isEqualTo(3);
        getSale(store, consumption).andExpect(status().isNotFound());
    }

    /** 잘못된 JSON 타입과 부족 재고가 어떤 차감도 남기지 않는지 확인한다. */
    @Test
    void rejectsInvalidDeductionInputsAndInsufficientStock() throws Exception {
        StoreFixture store = createStore();
        long item = createSaleItem(store, "병 음료", 1200);
        initialStock(store, item, 1).andExpect(status().isCreated());
        grantEntitlement(store.login().principal().accountId());
        String auth = store.authorization();

        postDeduction(store, "sales", auth, item, ",\"quantity\":1,\"amount\":\"1000\"")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        postDeduction(store, "sales", auth, item, ",\"quantity\":0")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("quantity"));
        postDeduction(store, "issues", auth, item, ",\"quantity\":1,\"loss\":null")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        postDeduction(store, "issues", auth, item, ",\"quantity\":1,\"loss\":1")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        postDeduction(store, "issues", auth, item, ",\"quantity\":2,\"loss\":false")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
        assertThat(balanceValue(item, "quantity")).isEqualTo(1);
        assertThat(balanceValue(item, "version")).isEqualTo(1);
        assertThat(movementCount(item)).isEqualTo(1);
    }

    /** 독립된 두 판매 API 요청이 마지막 재고를 두 번 차감하지 못하게 한다. */
    @Test
    void acceptsOnlyOneConcurrentSaleOfTheLastUnit() throws Exception {
        StoreFixture store = createStore();
        long item = createSaleItem(store, "병 음료", 1200);
        initialStock(store, item, 1).andExpect(status().isCreated());
        grantEntitlement(store.login().principal().accountId());

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
            Future<Integer> first = workers.submit(() -> attemptLastUnitSale(store, item, ready, start));
            Future<Integer> second = workers.submit(() -> attemptLastUnitSale(store, item, ready, start));
            boolean bothReady = ready.await(10, TimeUnit.SECONDS);
            start.countDown();
            assertThat(bothReady).isTrue();
            assertThat(List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(201, 409);
        }

        assertThat(balanceValue(item, "quantity")).isZero();
        assertThat(balanceValue(item, "version")).isEqualTo(2);
        assertThat(movementCount(item)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM stock_movement m JOIN stock_balance b ON b.id = m.stock_balance_id
                WHERE b.item_id = ? AND m.movement_type = 'SALE' AND m.quantity_before = 1
                  AND m.quantity_delta = -1 AND m.quantity_after = 0 AND m.balance_version = 2
                """, Long.class, item)).isEqualTo(1);
    }

    /** 유효 배정 점원은 입력할 수 있고, 판매 이력은 소유 점주만 조회한다. */
    @Test
    void enforcesEntitlementStoreBoundaryAndOwnerOnlySalesReads() throws Exception {
        StoreFixture store = createStore();
        StoreFixture foreign = createStore();
        long owner = store.login().principal().accountId();
        long item = createSaleItem(store, "병 음료", 1200);
        initialStock(store, item, 3).andExpect(status().isCreated());
        long staff = createStaff(owner, store.storeId());
        String staffAuth = authorization(startLogin(staff, AccountRole.STAFF));
        grantEntitlement(owner);

        postDeduction(store, "sales", foreign.authorization(), item, ",\"quantity\":1")
                .andExpect(status().isNotFound());
        postDeduction(foreign, "issues", staffAuth, item, ",\"quantity\":1")
                .andExpect(status().isNotFound());
        long sale = createdId(postDeduction(store, "sales", staffAuth, item, ",\"quantity\":1")
                .andExpect(status().isCreated()));
        postDeduction(store, "issues", staffAuth, item, ",\"quantity\":1").andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("SELECT actor_staff_id FROM stock_movement WHERE id = ?",
                Long.class, sale)).isEqualTo(staff);

        mvc.perform(get(deductionPath(store, "sales")).header(HttpHeaders.AUTHORIZATION, staffAuth))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(get(deductionPath(store, "sales") + "/{id}", sale).header(HttpHeaders.AUTHORIZATION, staffAuth))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        getSale(foreign, sale).andExpect(status().isNotFound());

        // JWT와 배정은 유지하고 이용권만 만료시켜 매 요청의 최신 상태 검사를 확인한다.
        jdbc.update("UPDATE entitlement SET expires_at = UTC_TIMESTAMP(6) - INTERVAL 1 SECOND WHERE owner_id = ?", owner);
        for (String endpoint : List.of("sales", "issues")) {
            postDeduction(store, endpoint, staffAuth, item, ",\"quantity\":1")
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        }
        getSale(store, sale).andExpect(status().isOk());
        assertThat(balanceValue(item, "quantity")).isEqualTo(1);
        assertThat(movementCount(item)).isEqualTo(3);
    }

    /** 한국 업무일의 양쪽 경계와 원본 판매 기준 페이지·품목 필터를 확인한다. */
    @Test
    void filtersSaleHistoryByBusinessDateAndItemInOriginalSaleOrder() throws Exception {
        StoreFixture store = createStore();
        long item = createSaleItem(store, "병 음료", 1200);
        long other = createSaleItem(store, "캔 음료", 1100);
        initialStock(store, item, 10).andExpect(status().isCreated());
        initialStock(store, other, 3).andExpect(status().isCreated());
        recordSaleAt(store, item, "2026-12-07T14:59:59.999999Z");
        long first = recordSaleAt(store, item, "2026-12-07T15:00:00Z");
        long second = recordSaleAt(store, item, "2026-12-07T15:00:00Z");
        recordSaleAt(store, other, "2026-12-08T14:59:59.999999Z");
        recordSaleAt(store, item, "2026-12-08T15:00:00Z");

        for (int page = 0; page < 3; page++) {
            ResultActions response = mvc.perform(get(deductionPath(store, "sales"))
                            .header(HttpHeaders.AUTHORIZATION, store.authorization())
                            .param("fromDate", "2026-12-08").param("toDate", "2026-12-08")
                            .param("itemId", Long.toString(item)).param("size", "1")
                            .param("page", Integer.toString(page)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(2));
            if (page == 2) {
                response.andExpect(jsonPath("$.data.items").isEmpty());
            } else {
                response.andExpect(jsonPath("$.data.items[0].id").value(is(page == 0 ? second : first), Long.class));
            }
        }
        mvc.perform(get(deductionPath(store, "sales")).header(HttpHeaders.AUTHORIZATION, store.authorization())
                        .param("fromDate", "2026-12-08").param("toDate", "2026-12-08"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(3));
    }

    /** 이미 연결된 정정·취소를 읽고 원본 판매 수량과 금액을 유지한다. */
    @Test
    void returnsOriginalAndEffectiveSaleValuesFromLinkedRevisions() throws Exception {
        StoreFixture store = createStore();
        long item = createSaleItem(store, "병 음료", 1200);
        initialStock(store, item, 5).andExpect(status().isCreated());
        grantEntitlement(store.login().principal().accountId());
        long sale = createdId(postDeduction(store, "sales", store.authorization(), item,
                ",\"quantity\":3,\"amount\":3000").andExpect(status().isCreated()));
        reviseSale(store, item, sale, 2, 1800);
        getSale(store, sale).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.quantity").value(3))
                .andExpect(jsonPath("$.data.amount").value(3000))
                .andExpect(jsonPath("$.data.effectiveQuantity").value(2))
                .andExpect(jsonPath("$.data.effectiveAmount").value(1800))
                .andExpect(jsonPath("$.data.cancelled").value(false));

        // 취소 API의 구현 없이, 기존 공통 서비스로 읽기 테스트에 필요한 취소 이력을 저장한다.
        transaction.executeWithoutResult(status -> changes.applyRevision(store.login().principal(),
                store.storeId(), item, MovementType.CANCELLATION, sale, "판매 취소 테스트",
                Instant.now(), original -> new StockChangeService.RevisionDelta(2, -1800L)));
        mvc.perform(get(deductionPath(store, "sales")).header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.items[0].quantity").value(3))
                .andExpect(jsonPath("$.data.items[0].amount").value(3000))
                .andExpect(jsonPath("$.data.items[0].effectiveQuantity").value(0))
                .andExpect(jsonPath("$.data.items[0].effectiveAmount").value(0))
                .andExpect(jsonPath("$.data.items[0].cancelled").value(true));
    }

    private int attemptLastUnitSale(StoreFixture store, long item, CountDownLatch ready, CountDownLatch start)
            throws Exception {
        ready.countDown();
        if (!start.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("동시 판매 시작 신호가 도착하지 않았습니다.");
        }
        MockHttpServletResponse response = postDeduction(store, "sales", store.authorization(), item, ",\"quantity\":1")
                .andReturn().getResponse();
        if (response.getStatus() == 409) {
            assertThat(json.readTree(response.getContentAsByteArray()).get("code").stringValue())
                    .isEqualTo("INSUFFICIENT_STOCK");
        }
        return response.getStatus();
    }

    /** 첫 응답을 받지 못한 호출자가 같은 키로 재확인해도 차감과 매출은 한 번만 기록한다. */
    @ParameterizedTest
    @CsvSource({"sales, amount, 12000, 13000", "issues, loss, false, true", "issues, loss, true, false"})
    void replaysDeductionWithoutApplyingStockOrRevenueTwice(
            String endpoint, String field, String value, String changed) throws Exception {
        StoreFixture store = createStore();
        long item = createSaleItem(store, "병 음료", 1200);
        initialStock(store, item, 100).andExpect(status().isCreated());
        grantEntitlement(store.login().principal().accountId());
        String key = UUID.randomUUID().toString();
        String body = """
                {"itemId":%d,"quantity":10,"%s":%s}
                """.formatted(item, field, value);

        // 최초 응답은 검증용으로만 보관하고 재요청에는 기존 키와 본문만 전달한다.
        ResultActions first = postKeyedDeduction(store, endpoint, key, body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.stock.quantity").value(90));
        long movement = createdId(first);
        postKeyedDeduction(store, endpoint, key, body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(movement))
                .andExpect(jsonPath("$.data.stock.quantity").value(90))
                .andExpect(jsonPath("$.data.stock.version").value(2));
        postKeyedDeduction(store, endpoint, key, body.replace(":" + value + "}", ":" + changed + "}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
        postKeyedDeduction(store, endpoint, key, body.replace("\"quantity\":10", "\"quantity\":11"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
        assertThat(balanceValue(item, "quantity")).isEqualTo(90);
        assertThat(movementCount(item)).isEqualTo(2);
        if ("sales".equals(endpoint)) {
            assertThat(jdbc.queryForObject("""
                    SELECT SUM(m.sales_amount_delta) FROM stock_movement m
                    JOIN stock_balance b ON b.id = m.stock_balance_id WHERE b.item_id = ?
                    """, Long.class, item)).isEqualTo(12000L);
        }

        // 같은 본문도 새 키면 별도 거래이며 이후 최초 키를 조회하면 당시 재고를 반환한다.
        postKeyedDeduction(store, endpoint, UUID.randomUUID().toString(), body)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.stock.quantity").value(80));
        postKeyedDeduction(store, endpoint, key, body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(movement))
                .andExpect(jsonPath("$.data.stock.quantity").value(90));
        assertThat(balanceValue(item, "quantity")).isEqualTo(80);
        assertThat(movementCount(item)).isEqualTo(3);
    }

    /** 판매와 출고의 키 공간은 분리하되 소비와 폐기·분실은 같은 출고 API에서 비교한다. */
    @Test
    void scopesDeductionKeysByApi() throws Exception {
        StoreFixture store = createStore();
        long item = createSaleItem(store, "병 음료", 1200);
        initialStock(store, item, 100).andExpect(status().isCreated());
        grantEntitlement(store.login().principal().accountId());
        String key = UUID.randomUUID().toString();
        String body = "{\"itemId\":" + item + ",\"quantity\":10}";
        for (String endpoint : List.of("sales", "issues")) {
            postKeyedDeduction(store, endpoint, "invalid", body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("Idempotency-Key"))
                    .andExpect(jsonPath("$.errors[0].code").value("INVALID_FORMAT"));
            long id = createdId(postKeyedDeduction(store, endpoint, key, body).andExpect(status().isCreated()));

            // API 기본값을 명시해도 필드를 생략했을 때와 동일한 요청으로 처리한다.
            List<String> defaults = "sales".equals(endpoint)
                    ? List.of("\"amount\":null", "\"amount\":0") : List.of("\"loss\":false");
            for (String field : defaults) {
                postKeyedDeduction(store, endpoint, key, body.replace("}", "," + field + "}"))
                        .andExpect(status().isCreated()).andExpect(jsonPath("$.data.id").value(id));
            }
        }
        assertThat(balanceValue(item, "quantity")).isEqualTo(80);
        assertThat(movementCount(item)).isEqualTo(3);
    }

    /** 점주와 점원이 서로 다른 키로 같은 재고를 차감해도 한 건만 반영한다. */
    @ParameterizedTest
    @CsvSource({"sales, sales", "sales, issues", "issues, issues"})
    void concurrentIndependentDeductionsRespectAvailableStock(String first, String second) throws Exception {
        StoreFixture owner = createStore();
        long ownerId = owner.login().principal().accountId();
        grantEntitlement(ownerId);
        long item = createSaleItem(owner, "쿠키", 1000);
        initialStock(owner, item, 100).andExpect(status().isCreated());
        LoginSessions.Login login = startLogin(createStaff(ownerId, owner.storeId()), AccountRole.STAFF);
        StoreFixture staff = new StoreFixture(owner.storeId(), login, authorization(login));
        CyclicBarrier start = new CyclicBarrier(2);
        try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
            Future<Integer> ownerStatus = workers.submit(() -> deductSeventy(owner, first, item, start));
            Future<Integer> staffStatus = workers.submit(() -> deductSeventy(staff, second, item, start));
            int firstStatus = ownerStatus.get(30, TimeUnit.SECONDS);
            int secondStatus = staffStatus.get(30, TimeUnit.SECONDS);
            assertThat(List.of(firstStatus, secondStatus)).containsExactlyInAnyOrder(201, 409);
            String winner = firstStatus == 201 ? first : second;
            assertThat(jdbc.queryForObject("""
                    SELECT COALESCE(SUM(m.sales_amount_delta), 0) FROM stock_movement m
                    JOIN stock_balance b ON b.id = m.stock_balance_id WHERE b.item_id = ?
                    """, Long.class, item)).isEqualTo("sales".equals(winner) ? 70000L : 0L);
        }
        assertThat(balanceValue(item, "quantity")).isEqualTo(30);
        assertThat(balanceValue(item, "version")).isEqualTo(2);
        assertThat(movementCount(item)).isEqualTo(2);
    }

    private int deductSeventy(StoreFixture actor, String endpoint, long item, CyclicBarrier start) throws Exception {
        String field = "sales".equals(endpoint) ? "\"amount\":70000" : "\"loss\":true";
        String body = "{\"itemId\":%d,\"quantity\":70,%s}".formatted(item, field);
        String key = UUID.randomUUID().toString();
        start.await(10, TimeUnit.SECONDS);
        ResultActions result = postKeyedDeduction(actor, endpoint, key, body);
        int status = result.andReturn().getResponse().getStatus();
        if (status == 409) {
            result.andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
        } else {
            result.andExpect(status().isCreated()).andExpect(jsonPath("$.data.stock.quantity").value(30));
        }
        return status;
    }

    /** 같은 키로 동시에 저장해도 두 요청이 같은 변동 ID를 받고 재고와 매출은 한 번만 반영된다. */
    @ParameterizedTest
    @CsvSource({"sales, amount, 12000", "issues, loss, false", "issues, loss, true"})
    void concurrentKeyedDeductionReturnsOneMovement(String endpoint, String field, String value) throws Exception {
        StoreFixture store = createStore();
        long item = createSaleItem(store, "병 음료", 1200);
        initialStock(store, item, 100).andExpect(status().isCreated());
        grantEntitlement(store.login().principal().accountId());
        String key = UUID.randomUUID().toString();
        String body = """
                {"itemId":%d,"quantity":10,"%s":%s}
                """.formatted(item, field, value);
        CyclicBarrier start = new CyclicBarrier(2);
        Callable<Long> submit = () -> {
            start.await(10, TimeUnit.SECONDS);
            return createdId(postKeyedDeduction(store, endpoint, key, body)
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.data.stock.quantity").value(90)));
        };
        try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
            Future<Long> first = workers.submit(submit);
            Future<Long> retry = workers.submit(submit);
            assertThat(first.get(30, TimeUnit.SECONDS)).isEqualTo(retry.get(30, TimeUnit.SECONDS));
        }
        assertThat(balanceValue(item, "quantity")).isEqualTo(90);
        assertThat(movementCount(item)).isEqualTo(2);
        if ("sales".equals(endpoint)) {
            assertThat(jdbc.queryForObject("""
                    SELECT SUM(m.sales_amount_delta) FROM stock_movement m
                    JOIN stock_balance b ON b.id = m.stock_balance_id WHERE b.item_id = ?
                    """, Long.class, item)).isEqualTo(12000L);
        }
    }

    /** 응답까지 기록한 트랜잭션을 롤백한 뒤 같은 키로 재시도하고, 배정 회수 후에는 재조회를 거절한다. */
    @ParameterizedTest
    @CsvSource({"sales", "issues"})
    void retriesKeyedDeductionAfterRollbackAndChecksCurrentAccess(String endpoint) throws Exception {
        StoreFixture store = createStore();
        long owner = store.login().principal().accountId();
        long item = createSaleItem(store, "병 음료", 1200);
        initialStock(store, item, 100).andExpect(status().isCreated());
        grantEntitlement(owner);
        long staffId = createStaff(owner, store.storeId());
        LoginSessions.Login login = startLogin(staffId, AccountRole.STAFF);
        StoreFixture staff = new StoreFixture(store.storeId(), login, authorization(login));
        String key = UUID.randomUUID().toString();
        String body = "{\"itemId\":" + item + ",\"quantity\":10}";
        transaction.executeWithoutResult(status -> {
            try {
                postKeyedDeduction(staff, endpoint, key, body).andExpect(status().isCreated());
                status.setRollbackOnly();
            } catch (Exception exception) {
                throw new IllegalStateException(exception);
            }
        });
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stock_deduction_request WHERE request_key = ?",
                Long.class, key)).isZero();
        assertThat(balanceValue(item, "quantity")).isEqualTo(100);
        assertThat(movementCount(item)).isEqualTo(1);
        postKeyedDeduction(staff, endpoint, key, body).andExpect(status().isCreated());
        jdbc.update("UPDATE staff_assignment SET deleted_at = UTC_TIMESTAMP(6) WHERE staff_id = ?", staffId);
        postKeyedDeduction(staff, endpoint, key, body).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // 같은 점포의 점주가 같은 키를 사용해도 독립된 거래로 처리한다.
        postKeyedDeduction(store, endpoint, key, body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.stock.quantity").value(80));
        jdbc.update("UPDATE entitlement SET expires_at = UTC_TIMESTAMP(6) - INTERVAL 1 SECOND WHERE owner_id = ?", owner);
        postKeyedDeduction(store, endpoint, key, body).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        assertThat(balanceValue(item, "quantity")).isEqualTo(80);
        assertThat(movementCount(item)).isEqualTo(3);
    }

    private ResultActions postKeyedDeduction(StoreFixture store, String endpoint, String key, String body)
            throws Exception {
        return mvc.perform(post(deductionPath(store, endpoint))
                .header(HttpHeaders.AUTHORIZATION, store.authorization())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions postDeduction(StoreFixture store, String endpoint, String auth, long item, String fields)
            throws Exception {
        return mvc.perform(post(deductionPath(store, endpoint)).header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON).content("{\"itemId\":" + item + fields + "}"));
    }

    private ResultActions getSale(StoreFixture store, long sale) throws Exception {
        return mvc.perform(get(deductionPath(store, "sales") + "/{id}", sale)
                .header(HttpHeaders.AUTHORIZATION, store.authorization()));
    }

    private static String deductionPath(StoreFixture store, String endpoint) {
        return "/api/stores/" + store.storeId() + "/" + endpoint;
    }

    private long createSaleItem(StoreFixture store, String name, long price) throws Exception {
        return createdId(postItem(store, saleItemBody(name, price)).andExpect(status().isCreated()));
    }

    private static String saleItemBody(String name, long price) {
        return """
                {"name":"%s","baseUnit":"EA","itemKind":"RETAIL","defaultSaleUnitPrice":%d,
                 "shortageThreshold":null,"overstockThreshold":null}
                """.formatted(name, price);
    }

    /** 목록 날짜 경계를 재현할 수 있도록 공통 서비스에 고정된 판매 시각을 전달한다. */
    private long recordSaleAt(StoreFixture store, long item, String occurredAt) {
        return transaction.execute(status -> changes.apply(store.login().principal(), store.storeId(), item,
                MovementType.SALE, -1, Instant.parse(occurredAt),
                new StockMovement.Source(null, null, null, null, 1200L, 0L)).getId());
    }

    /** DTO 바인딩 후에도 필드 누락·null·잘못된 JSON 타입을 계약대로 구분한다. */
    @Test
    void preservesRevisionValidationErrorsWithTypedRequests() throws Exception {
        StoreFixture store = createStore();
        String salePath = saleRevisionPath(store, 1, "corrections");
        String cancellationPath = saleRevisionPath(store, 1, "cancellations");
        String auth = store.authorization();

        for (String body : List.of("{\"quantity\":1,\"reason\":\"금액 수정\"}",
                "{\"quantity\":1,\"amount\":null,\"reason\":\"금액 수정\"}")) {
            postRevision(salePath, auth, body)
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("amount"))
                    .andExpect(jsonPath("$.errors[0].code").value("REQUIRED"));
        }
        for (String body : List.of("[]", "{\"quantity\":\"1\",\"amount\":0,\"reason\":\"수량 수정\"}",
                "{\"quantity\":1.5,\"amount\":0,\"reason\":\"수량 수정\"}")) {
            postRevision(salePath, auth, body)
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        postRevision(cancellationPath, auth, "{\"reason\":false}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        postRevision(cancellationPath, auth, "{\"reason\":\"   \"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("reason"))
                .andExpect(jsonPath("$.errors[0].code").value("REQUIRED"));
    }

    /** 최초 입고 수량을 보존하고 두 번째 정정은 직전 유효 수량과의 차이만 적용한다. */
    @Test
    void correctsReceiptLineFromItsLatestEffectiveQuantity() throws Exception {
        StoreFixture store = createStore();
        long owner = store.login().principal().accountId();
        grantEntitlement(owner);
        long item = createItem(store);
        long receipt = receiveForRevision(store, receiptInput(item, 5));
        long line = receiptLineId(receipt, item);
        String correction = receiptCorrectionPath(store, receipt, line);
        long otherItem = createReceiptItem(store, "다른 입고 품목");
        long otherReceipt = receiveForRevision(store, receiptInput(otherItem, 1));

        postRevision(receiptCorrectionPath(store, otherReceipt, line), store.authorization(),
                "{\"quantity\":3,\"reason\":\"다른 입고 상세\"}").andExpect(status().isNotFound());
        postRevision(correction, store.authorization(), "{\"quantity\":3,\"reason\":\"   \"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("reason"));
        postRevision(correction, store.authorization(), "{\"quantity\":3,\"reason\":\"  실제 입고 확인  \"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.movementIds.length()").value(1))
                .andExpect(jsonPath("$.data.stocks[0].quantity").value(3));

        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM stock_movement m JOIN stock_movement original ON original.id = m.revises_movement_id
                JOIN stock_receipt_line l ON l.id = original.receipt_line_id
                WHERE l.id = ? AND l.quantity = 5 AND original.movement_type = 'RECEIPT'
                  AND original.quantity_delta = 5 AND m.movement_type = 'CORRECTION'
                  AND m.quantity_delta = -2 AND m.reason = '실제 입고 확인' AND m.actor_owner_id = ?
                """, Long.class, line, owner)).isEqualTo(1);
        postRevision(correction, store.authorization(), "{\"quantity\":2,\"reason\":\"추가 확인\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.stocks[0].quantity").value(2));

        mvc.perform(get(receipts(store) + "/{id}", receipt).header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].quantity").value(5))
                .andExpect(jsonPath("$.data.items[0].effectiveQuantity").value(2));
        assertThat(receiptCount(store)).isEqualTo(2);
        assertThat(movementCount(item)).isEqualTo(3);
    }

    /** 같은 점포에서 신규 입고·실사는 공통으로 저장하고 기존 실입고 정정만 개별 권한으로 제한한다. */
    @ParameterizedTest(name = "실입고 정정 권한: {0}")
    @ValueSource(booleans = {false, true})
    void receiptCorrectionPermissionOnlyControlsCorrections(boolean canCorrect) throws Exception {
        StoreFixture store = createStore();
        long owner = store.login().principal().accountId();
        grantEntitlement(owner);
        long item = createItem(store);
        long staff = createStaff(owner, store.storeId());
        String staffAuth = authorization(startLogin(staff, AccountRole.STAFF));
        changeStaffPermissions(store, staff, false, canCorrect).andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, staffAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.staffContext.canCorrectReceipt").value(canCorrect));

        long receipt = createdId(postReceipt(store, staffAuth, clock.instant().toString(), receiptInput(item, 5))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.stocks[0].quantity").value(5)));
        postStocktake(store, staffAuth, item, 7, 1)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.stock.quantity").value(7));
        assertThat(stocktakeCount(item)).isEqualTo(1);

        long line = receiptLineId(receipt, item);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM stock_receipt r JOIN stock_receipt_line l ON l.stock_receipt_id = r.id
                JOIN stock_movement m ON m.receipt_line_id = l.id
                WHERE l.id = ? AND r.actor_staff_id = ? AND m.actor_staff_id = ?
                  AND m.movement_type = 'RECEIPT' AND m.quantity_delta = 5
                """, Long.class, line, staff, staff)).isEqualTo(1);
        ResultActions correction = postRevision(receiptCorrectionPath(store, receipt, line), staffAuth,
                "{\"quantity\":4,\"reason\":\"수량 재확인\"}");
        if (canCorrect) {
            correction.andExpect(status().isCreated()).andExpect(jsonPath("$.data.stocks[0].quantity").value(6));
        } else {
            correction.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }

        mvc.perform(get(receipts(store) + "/{id}", receipt).header(HttpHeaders.AUTHORIZATION, staffAuth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].quantity").value(5))
                .andExpect(jsonPath("$.data.items[0].effectiveQuantity").value(canCorrect ? 4 : 5));
        assertThat(receiptCount(store)).isEqualTo(1);
        assertThat(balanceValue(item, "quantity")).isEqualTo(canCorrect ? 6 : 7);
        assertThat(balanceValue(item, "version")).isEqualTo(canCorrect ? 3 : 2);
        assertThat(movementCount(item)).isEqualTo(canCorrect ? 3 : 2);
    }

    /** 정정 권한 점원의 입고 상세 정정만 허용하고, 작업자와 점포 범위를 남긴다. */
    @Test
    void allowsReceiptCorrectionPermissionButKeepsCancellationsAndSaleCorrectionOwnerOnly() throws Exception {
        StoreFixture store = createStore();
        StoreFixture foreign = createStore();
        long owner = store.login().principal().accountId();
        grantEntitlement(owner);
        long item = createItem(store);
        long receipt = receiveForRevision(store, receiptInput(item, 5));
        long line = receiptLineId(receipt, item);
        long sale = createdId(postDeduction(store, "sales", store.authorization(), item, ",\"quantity\":1")
                .andExpect(status().isCreated()));
        long staff = createStaff(owner, store.storeId());
        String staffAuth = authorization(startLogin(staff, AccountRole.STAFF));
        String correction = receiptCorrectionPath(store, receipt, line);
        String receiptUpdate = "{\"quantity\":4,\"reason\":\"수량 재확인\"}";
        String cancellation = "{\"reason\":\"기록 취소\"}";
        String saleUpdate = "{\"quantity\":1,\"amount\":100,\"reason\":\"금액 수정\"}";

        postRevision(correction, staffAuth, receiptUpdate)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        changeStaffPermissions(store, staff, false, true).andExpect(status().isOk());
        postRevision(correction, staffAuth, receiptUpdate)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.stocks[0].quantity").value(3));
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM stock_movement m JOIN stock_movement original ON original.id = m.revises_movement_id
                WHERE original.receipt_line_id = ? AND m.actor_type = 'STAFF' AND m.actor_staff_id = ?
                """, Long.class, line, staff)).isEqualTo(1);
        changeStaffPermissions(store, staff, false, false).andExpect(status().isOk());
        postRevision(correction, staffAuth, receiptUpdate)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        changeStaffPermissions(store, staff, false, true).andExpect(status().isOk());

        postRevision(receipts(store) + "/" + receipt + "/cancellations", staffAuth, cancellation)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        postRevision(saleRevisionPath(store, sale, "corrections"), staffAuth, saleUpdate)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        postRevision(saleRevisionPath(store, sale, "cancellations"), staffAuth, cancellation)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        postRevision(saleRevisionPath(foreign, sale, "corrections"), foreign.authorization(), saleUpdate)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        grantEntitlement(foreign.login().principal().accountId());
        postRevision(saleRevisionPath(foreign, sale, "corrections"), foreign.authorization(), saleUpdate)
                .andExpect(status().isNotFound());
        postRevision(correction, foreign.authorization(), receiptUpdate).andExpect(status().isNotFound());

        jdbc.update("UPDATE entitlement SET expires_at = UTC_TIMESTAMP(6) - INTERVAL 1 SECOND WHERE owner_id = ?", owner);
        postRevision(correction, staffAuth, receiptUpdate)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        assertThat(balanceValue(item, "quantity")).isEqualTo(3);
        assertThat(movementCount(item)).isEqualTo(3);
    }

    /** 두 번째 품목의 부족 재고로 전체 취소가 실패하면 앞선 차감도 롤백한다. */
    @Test
    void rollsBackMultiItemReceiptCancellationUntilEveryLineCanBeReversed() throws Exception {
        StoreFixture store = createStore();
        grantEntitlement(store.login().principal().accountId());
        long first = createItem(store);
        long second = createReceiptItem(store, "두 번째 품목");
        long receipt = receiveForRevision(store, receiptInput(second, 5) + "," + receiptInput(first, 5));
        String endpoint = receipts(store) + "/" + receipt + "/cancellations";
        String reason = "{\"reason\":\"입고 전체 취소\"}";

        postDeduction(store, "issues", store.authorization(), second, ",\"quantity\":4")
                .andExpect(status().isCreated());
        postRevision(endpoint, store.authorization(), reason)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));
        assertThat(balanceValue(first, "quantity")).isEqualTo(5);
        assertThat(balanceValue(first, "version")).isEqualTo(1);
        assertThat(balanceValue(second, "quantity")).isEqualTo(1);
        assertThat(balanceValue(second, "version")).isEqualTo(2);
        assertThat(movementCount(first)).isEqualTo(1);
        assertThat(movementCount(second)).isEqualTo(2);

        receiveForRevision(store, receiptInput(second, 4));
        postRevision(endpoint, store.authorization(), reason)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.movementIds.length()").value(2))
                .andExpect(jsonPath("$.data.stocks[0].quantity").value(0))
                .andExpect(jsonPath("$.data.stocks[1].quantity").value(0));
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(DISTINCT m.occurred_at) FROM stock_movement m
                JOIN stock_movement original ON original.id = m.revises_movement_id
                JOIN stock_receipt_line l ON l.id = original.receipt_line_id
                WHERE l.stock_receipt_id = ? AND m.movement_type = 'CANCELLATION'
                """, Long.class, receipt)).isEqualTo(1);
        assertThat(balanceValue(first, "version")).isEqualTo(2);
        assertThat(balanceValue(second, "version")).isEqualTo(4);
        postRevision(endpoint, store.authorization(), reason)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
        postRevision(receiptCorrectionPath(store, receipt, receiptLineId(receipt, first)),
                store.authorization(), "{\"quantity\":1,\"reason\":\"취소 후 재정정\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
        assertThat(movementCount(first)).isEqualTo(2);
        assertThat(movementCount(second)).isEqualTo(4);
    }

    /** 지난 업무 월의 원본을 보존하면서 취소 월에 수량·금액의 차이를 기록한다. */
    @Test
    void cancelsPreviousMonthSaleWithoutChangingItsOriginalQuantityOrAmount() throws Exception {
        StoreFixture store = createStore();
        grantEntitlement(store.login().principal().accountId());
        long item = createSaleItem(store, "병 음료", 3300);
        initialStock(store, item, 5).andExpect(status().isCreated());
        ZoneId korea = ZoneId.of("Asia/Seoul");
        LocalDate currentMonth = clock.instant().atZone(korea).toLocalDate().withDayOfMonth(1);
        LocalDate soldOn = currentMonth.minusMonths(1);
        Instant soldAt = soldOn.atStartOfDay(korea).toInstant();
        long sale = transaction.execute(status -> changes.apply(store.login().principal(),
                store.storeId(), item, MovementType.SALE, -3L, soldAt,
                new StockMovement.Source(null, null, null, null, 3300L, 10_000L)).getId());

        postRevision(saleRevisionPath(store, sale, "cancellations"), store.authorization(),
                "{\"reason\":\"지난달 판매 취소\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.stocks[0].quantity").value(5));
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM stock_movement
                WHERE id = ? AND business_date = ? AND quantity_delta = -3 AND sales_amount_delta = 10000
                """, Long.class, sale, soldOn)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM stock_movement
                WHERE revises_movement_id = ? AND movement_type = 'CANCELLATION'
                  AND business_date >= ? AND business_date < ?
                  AND quantity_delta = 3 AND sales_amount_delta = -10000
                """, Long.class, sale, currentMonth, currentMonth.plusMonths(1))).isEqualTo(1);
        getSale(store, sale).andExpect(status().isOk()).andExpect(jsonPath("$.data.quantity").value(3))
                .andExpect(jsonPath("$.data.amount").value(10_000))
                .andExpect(jsonPath("$.data.effectiveQuantity").value(0))
                .andExpect(jsonPath("$.data.effectiveAmount").value(0))
                .andExpect(jsonPath("$.data.cancelled").value(true));
        postRevision(saleRevisionPath(store, sale, "cancellations"), store.authorization(),
                "{\"reason\":\"중복 취소\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
        assertThat(balanceValue(item, "version")).isEqualTo(3);
        assertThat(movementCount(item)).isEqualTo(3);
    }

    /** 판매 정정 뒤 취소는 최초값이 아닌 직전 유효 수량과 금액을 반대로 반영한다. */
    @Test
    void saleCorrectionAndCancellationUseTheLatestQuantityAndAmount() throws Exception {
        StoreFixture store = createStore();
        grantEntitlement(store.login().principal().accountId());
        long item = createSaleItem(store, "병 음료", 1200);
        initialStock(store, item, 5).andExpect(status().isCreated());
        long sale = createdId(postDeduction(store, "sales", store.authorization(), item,
                ",\"quantity\":3,\"amount\":3000").andExpect(status().isCreated()));

        postRevision(saleRevisionPath(store, sale, "corrections"), store.authorization(),
                "{\"quantity\":2,\"amount\":1800,\"reason\":\"영수증 확인\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.stocks[0].quantity").value(3));
        postRevision(saleRevisionPath(store, sale, "cancellations"), store.authorization(),
                "{\"reason\":\"판매 취소\"}")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.stocks[0].quantity").value(5));

        assertThat(jdbc.queryForList("""
                SELECT quantity_delta FROM stock_movement WHERE revises_movement_id = ? ORDER BY balance_version
                """, Long.class, sale)).containsExactly(1L, 2L);
        assertThat(jdbc.queryForList("""
                SELECT sales_amount_delta FROM stock_movement WHERE revises_movement_id = ? ORDER BY balance_version
                """, Long.class, sale)).containsExactly(-1200L, -1800L);
        getSale(store, sale).andExpect(status().isOk()).andExpect(jsonPath("$.data.quantity").value(3))
                .andExpect(jsonPath("$.data.amount").value(3000))
                .andExpect(jsonPath("$.data.effectiveQuantity").value(0))
                .andExpect(jsonPath("$.data.effectiveAmount").value(0));
    }

    /** 실입고는 품목별로 유효 표본을 모으고 여러 경고를 한 번에 반환한다. */
    @Test
    void receiptQuantityCheckUsesEffectiveRecentHistoryPerItem() throws Exception {
        StoreFixture store = createStore();
        long owner = store.login().principal().accountId();
        grantEntitlement(owner);
        String staff = authorization(startLogin(createStaff(owner, store.storeId()), AccountRole.STAFF));
        long beans = createReceiptItem(store, "원두");
        long powder = createReceiptItem(store, "파우더");
        String path = receipts(store) + "/quantity-check";
        String input = "{\"items\":[" + receiptInput(beans, 9000) + "," + receiptInput(powder, 8) + "]}";

        for (int index = 0; index < 4; index++) {
            receiveForRevision(store, receiptInput(beans, 3000) + "," + receiptInput(powder, 2));
        }
        postRevision(path, staff, input).andExpect(status().isOk()).andExpect(jsonPath("$.data.warnings").isEmpty());
        long corrected = receiveForRevision(store, receiptInput(beans, 3000) + "," + receiptInput(powder, 9));
        postRevision(path, staff, "{\"items\":[" + receiptInput(beans, 8999) + "]}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.warnings").isEmpty());
        postRevision(receiptCorrectionPath(store, corrected, receiptLineId(corrected, powder)), store.authorization(),
                "{\"quantity\":2,\"reason\":\"오입력\"}").andExpect(status().isCreated());
        for (int index = 0; index < 5; index++) {
            receiveForRevision(store, receiptInput(powder, 3));
        }
        // 나중에 등록한 과거 입고와 가장 최근에 취소한 건은 모두 제외해야 중앙값이 2.5가 된다.
        postReceipt(store, store.authorization(), "2026-12-07T09:30:00+09:00", receiptInput(powder, 9))
                .andExpect(status().isCreated());
        long cancelled = receiveForRevision(store, receiptInput(powder, 9));
        postRevision(receipts(store) + "/" + cancelled + "/cancellations", store.authorization(),
                "{\"reason\":\"중복 입고\"}").andExpect(status().isCreated());

        long count = receiptCount(store);
        postRevision(path, staff, input).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.warnings.length()").value(2))
                .andExpect(jsonPath("$.data.warnings[0].itemId").value(beans))
                .andExpect(jsonPath("$.data.warnings[0].medianQuantity").value(3000.0))
                .andExpect(jsonPath("$.data.warnings[0].multiple").value(3.0))
                .andExpect(jsonPath("$.data.warnings[1].itemId").value(powder))
                .andExpect(jsonPath("$.data.warnings[1].medianQuantity").value(2.5))
                .andExpect(jsonPath("$.data.warnings[1].multiple").value(3.2));
        assertThat(receiptCount(store)).isEqualTo(count);
        assertThat(balanceValue(beans, "quantity")).isEqualTo(15000);
        assertThat(balanceValue(powder, "quantity")).isEqualTo(34);
    }

    /** 판매 정정·취소를 반영한 뒤 점원에게는 경고 여부만 공개한다. */
    @Test
    void saleQuantityCheckUsesLatestTenAndHidesComparisonFromStaff() throws Exception {
        StoreFixture store = createStore();
        long owner = store.login().principal().accountId();
        grantEntitlement(owner);
        String staff = authorization(startLogin(createStaff(owner, store.storeId()), AccountRole.STAFF));
        long item = createSaleItem(store, "쿠키", 1000);
        initialStock(store, item, 100).andExpect(status().isCreated());
        String path = deductionPath(store, "sales/quantity-check");
        String auth = store.authorization();
        long corrected = 0;
        long cancelled = 0;
        int[] quantities = {9, 9, 2, 2, 2, 2, 3, 3, 3, 3, 3, 9};
        for (int index = 0; index < quantities.length; index++) {
            long sale = createdId(postDeduction(store, "sales", auth, item, ",\"quantity\":" + quantities[index])
                    .andExpect(status().isCreated()));
            if (index == 1) corrected = sale;
            if (index == 3) {
                postRevision(path, auth, receiptInput(item, 50)).andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.warning").value(false));
            }
            cancelled = sale;
        }
        postRevision(saleRevisionPath(store, corrected, "corrections"), auth,
                "{\"quantity\":2,\"amount\":2000,\"reason\":\"수량 정정\"}").andExpect(status().isCreated());
        postRevision(saleRevisionPath(store, cancelled, "cancellations"), auth,
                "{\"reason\":\"판매 취소\"}").andExpect(status().isCreated());

        long count = movementCount(item);
        postRevision(path, auth, receiptInput(item, 12)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.warning").value(false));
        postRevision(path, auth, receiptInput(item, 13)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.warning").value(true))
                .andExpect(jsonPath("$.data.medianQuantity").value(2.5))
                .andExpect(jsonPath("$.data.multiple").value(5.2));
        postRevision(path, staff, receiptInput(item, 13)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.warning").value(true))
                .andExpect(jsonPath("$.data.length()").value(1));
        assertThat(movementCount(item)).isEqualTo(count);
        assertThat(balanceValue(item, "quantity")).isEqualTo(66);
    }

    /** 비교 요청도 저장과 같은 점포 소유권·이용권 및 양수 검증을 적용한다. */
    @Test
    void rejectsQuantityCheckOutsideStoreOrWithoutEntitlementOrPositiveInput() throws Exception {
        StoreFixture store = createStore();
        StoreFixture foreign = createStore();
        String receiptPath = receipts(store) + "/quantity-check";
        String salePath = deductionPath(store, "sales/quantity-check");
        String line = receiptInput(1, 10);
        String body = "{\"items\":[" + line + "]}";
        postRevision(receiptPath, foreign.authorization(), body).andExpect(status().isNotFound());
        postRevision(salePath, foreign.authorization(), line).andExpect(status().isNotFound());
        postRevision(receiptPath, store.authorization(), body).andExpect(status().isForbidden());
        postRevision(salePath, store.authorization(), line).andExpect(status().isForbidden());
        grantEntitlement(store.login().principal().accountId());
        postRevision(receiptPath, store.authorization(), "{\"items\":[" + receiptInput(1, 0) + "]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("items[0].quantity"));
        postRevision(salePath, store.authorization(), receiptInput(1, 0))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("quantity"));
    }

    private ResultActions postRevision(String path, String authorization, String body) throws Exception {
        return mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long receiveForRevision(StoreFixture store, String lines) throws Exception {
        return createdId(postReceipt(store, store.authorization(), "2026-12-08T09:30:00+09:00", lines)
                .andExpect(status().isCreated()));
    }

    private long receiptLineId(long receipt, long item) {
        return jdbc.queryForObject("SELECT id FROM stock_receipt_line WHERE stock_receipt_id = ? AND item_id = ?",
                Long.class, receipt, item);
    }

    private static String receiptCorrectionPath(StoreFixture store, long receipt, long line) {
        return receipts(store) + "/" + receipt + "/lines/" + line + "/corrections";
    }

    private static String saleRevisionPath(StoreFixture store, long sale, String action) {
        return deductionPath(store, "sales") + "/" + sale + "/" + action;
    }

    /** 공통화 전 형식으로 저장된 요청을 재전송하면 최초 응답을 복원하고 이후 재고를 유지한다. */
    @Test
    void replaysLegacyReceiptKeyWithoutChangingLaterStock() throws Exception {
        StoreFixture store = createStore();
        long owner = store.login().principal().accountId();
        grantEntitlement(owner);
        long item = createItem(store);
        String key = UUID.randomUUID().toString();
        long original = createdId(postReceipt(store, store.authorization(), "2026-12-08T09:30:00+09:00",
                receiptInput(item, 2)).andExpect(status().isCreated()));

        // 새 서비스의 직렬화와 독립적으로 기존 UTC 시각·품목·수량 비교값과 성공 JSON을 구성한다.
        jdbc.update("""
                INSERT INTO stock_receipt_request
                    (store_id, actor_type, actor_account_id, request_key, request_hash, receipt_id, response_body)
                VALUES (?, 'OWNER', ?, ?, UNHEX(SHA2(?, 256)), ?, ?)
                """, store.storeId(), owner, key, "2026-12-08T00:30:00Z|" + item + ":2", original,
                """
                {"id":%d,"stocks":[{"itemId":%d,"quantity":2,"unit":"G","version":1}]}
                """.formatted(original, item));
        postReceipt(store, store.authorization(), "2026-12-08T10:30:00+09:00", receiptInput(item, 3))
                .andExpect(status().isCreated());
        postKeyedReceipt(store, key, item, 2).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(original))
                .andExpect(jsonPath("$.data.stocks[0].quantity").value(2))
                .andExpect(jsonPath("$.data.stocks[0].version").value(1));
        assertThat(receiptCount(store)).isEqualTo(2);
        assertThat(balanceValue(item, "quantity")).isEqualTo(5);
        assertThat(balanceValue(item, "version")).isEqualTo(2);
        assertThat(movementCount(item)).isEqualTo(2);
    }

    /** 같은 내용의 별개 입고는 새 키로 저장하고, 기존 키의 응답은 최초 현재고까지 보존한다. */
    @Test
    void separateReceiptKeysPreserveIdenticalRealReceipts() throws Exception {
        StoreFixture store = createStore();
        grantEntitlement(store.login().principal().accountId());
        long item = createItem(store);
        String firstKey = UUID.randomUUID().toString();
        String secondKey = UUID.randomUUID().toString();

        long first = createdId(postKeyedReceipt(store, firstKey, item, 2).andExpect(status().isCreated()));
        long second = createdId(postKeyedReceipt(store, secondKey, item, 2).andExpect(status().isCreated()));
        long replay = createdId(postKeyedReceipt(store, firstKey, item, 2).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.stocks[0].quantity").value(2))
                .andExpect(jsonPath("$.data.stocks[0].version").value(1)));

        assertThat(second).isNotEqualTo(first);
        assertThat(replay).isEqualTo(first);
        postKeyedReceipt(store, firstKey, item, 3).andExpect(status().isConflict());
        assertThat(receiptCount(store)).isEqualTo(2);
        assertThat(balanceValue(item, "quantity")).isEqualTo(4);
    }

    /** 첫 요청의 커밋이 늦어질 때도 같은 키로 재시도하면 재고를 한 번만 반영한다. */
    @Test
    void concurrentReceiptRetriesWaitForFirstCommitAndReuseItsResult() throws Exception {
        StoreFixture store = createStore();
        grantEntitlement(store.login().principal().accountId());
        long item = createItem(store);
        String key = UUID.randomUUID().toString();
        CountDownLatch firstWritten = new CountDownLatch(1);
        CountDownLatch allowCommit = new CountDownLatch(1);
        CountDownLatch retryStarted = new CountDownLatch(1);

        try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
            Future<Long> first = workers.submit(() -> transaction.execute(status -> {
                try {
                    long id = createdId(postKeyedReceipt(store, key, item, 2).andExpect(status().isCreated()));
                    firstWritten.countDown();
                    assertThat(allowCommit.await(10, TimeUnit.SECONDS)).isTrue();
                    return id;
                } catch (Exception exception) {
                    throw new IllegalStateException(exception);
                }
            }));
            try {
                assertThat(firstWritten.await(10, TimeUnit.SECONDS)).isTrue();
                Future<Long> retry = workers.submit(() -> {
                    retryStarted.countDown();
                    return createdId(postKeyedReceipt(store, key, item, 2).andExpect(status().isCreated()));
                });
                assertThat(retryStarted.await(5, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> retry.get(300, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
                allowCommit.countDown();
                assertThat(retry.get(10, TimeUnit.SECONDS)).isEqualTo(first.get(10, TimeUnit.SECONDS));
                assertReceiptMovement(first.get(10, TimeUnit.SECONDS), item, 2);
            } finally {
                allowCommit.countDown();
            }
        }
        assertThat(receiptCount(store)).isEqualTo(1);
        assertThat(balanceValue(item, "quantity")).isEqualTo(2);
        assertThat(balanceValue(item, "version")).isEqualTo(1);
    }

    /** 같은 업무 시각을 사용해 요청 키의 차이만 비교한다. */
    private ResultActions postKeyedReceipt(StoreFixture store, String key, long item, long quantity) throws Exception {
        return mvc.perform(post(receipts(store))
                .header(HttpHeaders.AUTHORIZATION, store.authorization())
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"receivedAt":"2026-12-08T09:30:00+09:00","items":[%s]}
                        """.formatted(receiptInput(item, quantity))));
    }

    /** 역순으로 요청해도 원래 응답 순서와 입고 상세·현재고·변동 연결이 일치한다. */
    @Test
    void createsOneReceiptAndLinksBothStockMovementsToItsLines() throws Exception {
        StoreFixture store = createStore();
        grantEntitlement(store.login().principal().accountId());
        long beans = createItem(store);
        long milk = createReceiptItem(store, "우유");

        ResultActions result = postReceipt(store, store.authorization(), "2026-12-08T09:30:00+09:00",
                receiptInput(milk, 4) + "," + receiptInput(beans, 10))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.data.stocks.length()").value(2))
                .andExpect(jsonPath("$.data.stocks[0].itemId").value(is(milk), Long.class))
                .andExpect(jsonPath("$.data.stocks[0].quantity").value(4))
                .andExpect(jsonPath("$.data.stocks[0].version").value(1))
                .andExpect(jsonPath("$.data.stocks[1].itemId").value(is(beans), Long.class))
                .andExpect(jsonPath("$.data.stocks[1].quantity").value(10))
                .andExpect(jsonPath("$.data.stocks[1].version").value(1));
        long receipt = createdId(result);
        long owner = store.login().principal().accountId();

        assertThat(receiptCount(store)).isEqualTo(1);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM stock_receipt
                WHERE id = ? AND actor_type = 'OWNER' AND actor_owner_id = ? AND actor_staff_id IS NULL
                """, Long.class, receipt, owner)).isEqualTo(1);
        assertReceiptMovement(receipt, beans, 10);
        assertReceiptMovement(receipt, milk, 4);
    }

    /** 잘못된 입력과 품목 범위 위반을 구분하고 어느 품목도 반영하지 않는다. */
    @Test
    void rejectsForeignDuplicateInactiveAndInvalidReceiptLines() throws Exception {
        StoreFixture store = createStore();
        StoreFixture foreign = createStore();
        grantEntitlement(store.login().principal().accountId());
        long first = createItem(store);
        long inactive = createReceiptItem(store, "삭제할 품목");
        long foreignItem = createItem(foreign);
        String time = "2026-12-08T09:30:00+09:00";
        String firstLine = receiptInput(first, 3);
        mvc.perform(delete(items(store) + "/{id}", inactive)
                        .header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isNoContent());

        for (long invalidItem : List.of(foreignItem, inactive, Long.MAX_VALUE, first)) {
            postReceipt(store, store.authorization(), time, firstLine + "," + receiptInput(invalidItem, 2))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("items[1].itemId"));
        }
        postReceipt(store, store.authorization(), time, firstLine + "," + receiptInput(inactive, 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("items[1].quantity"));
        postReceipt(store, store.authorization(), time,
                firstLine + ",{\"itemId\":" + inactive + ",\"quantity\":1.5}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        assertThat(receiptCount(store)).isZero();
        assertThat(balanceValue(first, "quantity")).isZero();
        assertThat(balanceValue(first, "version")).isZero();
        assertThat(movementCount(first)).isZero();
        assertThat(balanceValue(foreignItem, "quantity")).isZero();
    }

    /** 첫 품목이 실제로 반영된 뒤 둘째 품목에서 오버플로가 나도 전체 저장을 되돌린다. */
    @Test
    void rollsBackEarlierReceiptLineWhenSecondStockUpdateOverflows() throws Exception {
        StoreFixture store = createStore();
        grantEntitlement(store.login().principal().accountId());
        long first = createItem(store);
        long second = createReceiptItem(store, "가득 찬 품목");
        mvc.perform(post(items(store) + "/{id}/initial-stock", second)
                        .header(HttpHeaders.AUTHORIZATION, store.authorization())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":" + Long.MAX_VALUE + "}"))
                .andExpect(status().isCreated());

        postReceipt(store, store.authorization(), "2026-12-08T09:30:00+09:00",
                receiptInput(first, 3) + "," + receiptInput(second, 1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("items[1].quantity"));

        assertThat(receiptCount(store)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM stock_receipt_line WHERE item_id IN (?, ?)", Long.class, first, second))
                .isZero();
        assertThat(balanceValue(first, "quantity")).isZero();
        assertThat(balanceValue(first, "version")).isZero();
        assertThat(movementCount(first)).isZero();
        assertThat(balanceValue(second, "quantity")).isEqualTo(Long.MAX_VALUE);
        assertThat(balanceValue(second, "version")).isEqualTo(1);
        assertThat(movementCount(second)).isEqualTo(1);
    }

    /** 활성 배정과 이용권을 검사하며 실제 점원 작업자를 보존한다. */
    @Test
    void requiresStoreScopeAndEntitlementForReceiptWritesAndStaffReads() throws Exception {
        StoreFixture store = createStore();
        StoreFixture foreign = createStore();
        long owner = store.login().principal().accountId();
        long staff = createStaff(owner, store.storeId());
        String staffAuthorization = authorization(startLogin(staff, AccountRole.STAFF));
        long item = createItem(store);
        String time = "2026-12-08T09:30:00+09:00";
        String line = receiptInput(item, 2);

        postReceipt(store, foreign.authorization(), time, line).andExpect(status().isNotFound());
        postReceipt(foreign, staffAuthorization, time, line).andExpect(status().isNotFound());
        postReceipt(store, store.authorization(), time, line)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        grantEntitlement(owner);
        long id = createdId(postReceipt(store, staffAuthorization, time, line).andExpect(status().isCreated()));
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM stock_receipt
                WHERE id = ? AND actor_type = 'STAFF' AND actor_staff_id = ? AND actor_owner_id IS NULL
                """, Long.class, id, staff)).isEqualTo(1);
        mvc.perform(get(receipts(store) + "/{id}", id).header(HttpHeaders.AUTHORIZATION, staffAuthorization))
                .andExpect(status().isOk());
        mvc.perform(get(receipts(foreign) + "/{id}", id).header(HttpHeaders.AUTHORIZATION, foreign.authorization()))
                .andExpect(status().isNotFound());

        // 기존 배정과 JWT를 유지한 채 이용권만 만료시켜 현재 상태가 적용되는지 확인한다.
        jdbc.update("UPDATE entitlement SET expires_at = UTC_TIMESTAMP(6) - INTERVAL 1 SECOND WHERE owner_id = ?", owner);
        postReceipt(store, staffAuthorization, time, line)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        mvc.perform(get(receipts(store)).header(HttpHeaders.AUTHORIZATION, staffAuthorization))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(get(receipts(store) + "/{id}", id).header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isOk());
        assertThat(receiptCount(store)).isEqualTo(1);
        assertThat(balanceValue(item, "quantity")).isEqualTo(2);
    }

    /** KST 양쪽 날짜 경계, 품목 필터, 동일 시각의 정렬 및 빈 페이지 건수를 검증한다. */
    @Test
    void filtersAndPagesReceiptHeadersWithoutDroppingSiblingLines() throws Exception {
        StoreFixture store = createStore();
        grantEntitlement(store.login().principal().accountId());
        long beans = createItem(store);
        long milk = createReceiptItem(store, "우유");
        String beansLine = receiptInput(beans, 2);
        String milkLine = receiptInput(milk, 3);
        String auth = store.authorization();

        postReceipt(store, auth, "2026-12-07T14:59:59.999999Z", beansLine).andExpect(status().isCreated());
        long first = createdId(postReceipt(store, auth, "2026-12-07T15:00:00Z", beansLine)
                .andExpect(status().isCreated()));
        long second = createdId(postReceipt(store, auth, "2026-12-08T00:00:00+09:00", beansLine + "," + milkLine)
                .andExpect(status().isCreated()));
        postReceipt(store, auth, "2026-12-08T23:59:59+09:00", milkLine).andExpect(status().isCreated());
        postReceipt(store, auth, "2026-12-09T00:00:00+09:00", beansLine).andExpect(status().isCreated());

        for (int page = 0; page <= 2; page++) {
            ResultActions result = mvc.perform(get(receipts(store)).header(HttpHeaders.AUTHORIZATION, auth)
                            .param("fromDate", "2026-12-08").param("toDate", "2026-12-08")
                            .param("itemId", Long.toString(beans)).param("size", "1")
                            .param("page", Integer.toString(page)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(2));
            if (page == 0) {
                result.andExpect(jsonPath("$.data.items[0].id").value(is(second), Long.class))
                        .andExpect(jsonPath("$.data.items[0].items.length()").value(2));
            } else if (page == 1) {
                result.andExpect(jsonPath("$.data.items[0].id").value(is(first), Long.class));
            } else {
                result.andExpect(jsonPath("$.data.items").isEmpty());
            }
        }
        mvc.perform(get(receipts(store)).header(HttpHeaders.AUTHORIZATION, auth)
                        .param("fromDate", "2026-12-08").param("toDate", "2026-12-08"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(3));
    }

    /** 같은 원본 입고의 최초 수량을 보존하면서 정정 및 취소 증감량을 조회에 반영한다. */
    @Test
    void preservesOriginalReceiptQuantityAfterRevisionAndCancellation() throws Exception {
        StoreFixture store = createStore();
        grantEntitlement(store.login().principal().accountId());
        long item = createItem(store);
        long id = createdId(postReceipt(store, store.authorization(), "2026-12-08T09:30:00+09:00",
                receiptInput(item, 10)).andExpect(status().isCreated()));
        long originalMovement = jdbc.queryForObject("""
                SELECT m.id FROM stock_movement m JOIN stock_receipt_line l ON l.id = m.receipt_line_id
                WHERE l.stock_receipt_id = ? AND l.item_id = ?
                """, Long.class, id, item);

        reviseReceipt(store, item, originalMovement, MovementType.CORRECTION, 7);
        mvc.perform(get(receipts(store) + "/{id}", id).header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.cancelled").value(false))
                .andExpect(jsonPath("$.data.items[0].quantity").value(10))
                .andExpect(jsonPath("$.data.items[0].effectiveQuantity").value(7));

        reviseReceipt(store, item, originalMovement, MovementType.CANCELLATION, 0);
        mvc.perform(get(receipts(store)).header(HttpHeaders.AUTHORIZATION, store.authorization()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].cancelled").value(true))
                .andExpect(jsonPath("$.data.items[0].items[0].quantity").value(10))
                .andExpect(jsonPath("$.data.items[0].items[0].effectiveQuantity").value(0));
    }

    private ResultActions postReceipt(StoreFixture store, String auth, String receivedAt, String lines)
            throws Exception {
        return mvc.perform(post(receipts(store)).header(HttpHeaders.AUTHORIZATION, auth)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"receivedAt":"%s","items":[%s]}
                        """.formatted(receivedAt, lines)));
    }

    private static String receiptInput(long itemId, long quantity) {
        return "{\"itemId\":%d,\"quantity\":%d}".formatted(itemId, quantity);
    }

    private static String receipts(StoreFixture store) {
        return "/api/stores/" + store.storeId() + "/receipts";
    }

    private long createdId(ResultActions actions) throws Exception {
        return json.readTree(actions.andReturn().getResponse().getContentAsByteArray())
                .get("data").get("id").asLong();
    }

    private long createReceiptItem(StoreFixture store, String name) throws Exception {
        ResultActions response = postItem(store, ITEM_JSON.replace("원두", name)).andExpect(status().isCreated());
        return createdId(response);
    }

    private long receiptCount(StoreFixture store) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM stock_receipt WHERE store_id = ?",
                Long.class, store.storeId());
    }

    /** 변동이 같은 입고 원본과 현재고 버전을 가리키는지 DB에서 대조한다. */
    private void assertReceiptMovement(long receipt, long item, long quantity) {
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM stock_receipt_line l
                JOIN stock_movement m ON m.receipt_line_id = l.id
                JOIN stock_balance b ON b.id = m.stock_balance_id
                WHERE l.stock_receipt_id = ? AND l.item_id = ? AND b.item_id = l.item_id
                  AND l.quantity = ? AND b.quantity = l.quantity AND b.version = m.balance_version
                  AND m.movement_type = 'RECEIPT' AND m.quantity_delta = l.quantity
                  AND m.quantity_after = b.quantity AND m.quantity_before = 0
                """, Long.class, receipt, item, quantity)).isEqualTo(1);
    }

    private void expectStockAlerts(String path, StoreFixture fixture, boolean headerEnabled,
                                   boolean emailEnabled, String dailySendAt) throws Exception {
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, fixture.authorization()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.headerEnabled").value(headerEnabled))
                .andExpect(jsonPath("$.data.emailEnabled").value(emailEnabled))
                .andExpect(jsonPath("$.data.dailySendAt").value(dailySendAt));
    }

    /** 테스트에서 추가한 데이터와 Redis 로그인만 정리한다. */
    @AfterEach
    void removeFixtures() {
        for (LoginSessions.Login login : logins) {
            sessions.revoke(login.principal());
        }
        for (long owner : owners) {
            jdbc.update("""
                    DELETE a FROM stock_deduction_request a JOIN store s ON s.id = a.store_id
                    WHERE s.owner_id = ?
                    """, owner);
            jdbc.update("""
                    DELETE a FROM stock_receipt_request a JOIN store s ON s.id = a.store_id
                    WHERE s.owner_id = ?
                    """, owner);
            jdbc.update("DELETE FROM email_delivery WHERE notification_id IN "
                    + "(SELECT id FROM notification WHERE owner_id = ?)", owner);
            jdbc.update("DELETE FROM notification WHERE owner_id = ?", owner);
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
            // 변동 이력에서 참조가 사라진 뒤 입고 상세와 헤더를 차례로 삭제한다.
            jdbc.update("""
                    DELETE l FROM stock_receipt_line l JOIN stock_receipt r ON r.id = l.stock_receipt_id
                    JOIN store s ON s.id = r.store_id WHERE s.owner_id = ?
                    """, owner);
            jdbc.update("""
                    DELETE r FROM stock_receipt r JOIN store s ON s.id = r.store_id WHERE s.owner_id = ?
                    """, owner);
            jdbc.update("DELETE FROM stock_balance WHERE store_id IN (SELECT id FROM store WHERE owner_id = ?)", owner);
            jdbc.update("""
                    DELETE r FROM item_reorder_setting r JOIN item i ON i.id = r.item_id
                    JOIN store s ON s.id = i.store_id WHERE s.owner_id = ?
                    """, owner);
            jdbc.update("DELETE FROM item WHERE store_id IN (SELECT id FROM store WHERE owner_id = ?)", owner);
            jdbc.update("DELETE FROM store_onboarding_step WHERE store_id IN (SELECT id FROM store WHERE owner_id = ?)", owner);
            jdbc.update("DELETE FROM store_usage_day WHERE store_id IN (SELECT id FROM store WHERE owner_id = ?)", owner);
            jdbc.update("DELETE FROM store_season WHERE store_id IN (SELECT id FROM store WHERE owner_id = ?)", owner);
            jdbc.update("""
                    DELETE e FROM staff_assignment_event e JOIN staff_assignment a ON a.id = e.assignment_id
                    JOIN staff s ON s.id = a.staff_id WHERE s.owner_id = ?
                    """, owner);
            jdbc.update("DELETE FROM staff_assignment WHERE staff_id IN (SELECT id FROM staff WHERE owner_id = ?)", owner);
            jdbc.update("DELETE FROM staff WHERE owner_id = ?", owner);
            jdbc.update("DELETE FROM entitlement WHERE owner_id = ?", owner);
            jdbc.update("DELETE r FROM refund r JOIN payment p ON p.id = r.payment_id WHERE p.owner_id = ?", owner);
            jdbc.update("DELETE FROM payment WHERE owner_id = ?", owner);
            jdbc.update("DELETE FROM store WHERE owner_id = ?", owner);
            jdbc.update("DELETE FROM owner WHERE id = ?", owner);
        }
        owners.clear();
        logins.clear();
    }

    private int startInitialStock(StoreFixture fixture, long item, CountDownLatch ready, CountDownLatch start)
            throws Exception {
        ready.countDown();
        if (!start.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("동시 초기화 시작 신호가 도착하지 않았습니다.");
        }
        return initialStock(fixture, item, 0).andReturn().getResponse().getStatus();
    }

    /** 별도 작업자 스레드에서 실제 출고 서비스를 호출해 마지막 1개를 경쟁한다. */
    private boolean deductLastUnit(StoreFixture fixture, long item, CountDownLatch ready, CountDownLatch start) {
        ready.countDown();
        try {
            if (!start.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("동시 차감 시작 신호가 도착하지 않았습니다.");
            }
            deductions.createIssue(fixture.login().principal(), fixture.storeId(), null,
                    new StockDeductionRequest.Issue(item, 1, false));
            return true;
        } catch (BusinessException denied) {
            assertThat(denied.code()).isEqualTo(ErrorCode.INSUFFICIENT_STOCK);
            return false;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("동시 차감 준비가 중단됐습니다.", interrupted);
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
                    List<Map<String,Object>> effectiveChanges = jdbc.queryForList("""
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

    private long createItemWithThreshold(StoreFixture fixture, String name, int shortageThreshold) throws Exception {
        return createItemWithThresholds(fixture, name, shortageThreshold, 30);
    }

    private long createItemWithThresholds(StoreFixture fixture, String name,
                                          Integer shortageThreshold, Integer overstockThreshold) throws Exception {
        String body = ITEM_JSON.replace("\"name\":\"원두\"", "\"name\":\"" + name + "\"")
                .replace("\"shortageThreshold\":10", "\"shortageThreshold\":" + shortageThreshold)
                .replace("\"overstockThreshold\":30", "\"overstockThreshold\":" + overstockThreshold);
        byte[] response = postItem(fixture, body).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsByteArray();
        return json.readTree(response).get("data").get("id").asLong();
    }

    private void enableHeaderOnly(StoreFixture... stores) {
        for (StoreFixture store : stores) {
            jdbc.update("UPDATE store SET stock_header_enabled = TRUE, stock_email_enabled = FALSE WHERE id = ?",
                    store.storeId());
        }
    }

    private void runAtNotificationSaveBarrier(Runnable first, Runnable second) throws Exception {
        CyclicBarrier bothSavingAlerts = new CyclicBarrier(2);
        doAnswer(invocation -> {
            bothSavingAlerts.await(20, TimeUnit.SECONDS);
            Notification notification = invocation.getArgument(0);
            entityManager.persist(notification);
            return notification;
        }).when(notifications).save(any(Notification.class));

        try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
            Future<?> firstResult = workers.submit(first);
            Future<?> secondResult = workers.submit(second);
            firstResult.get(40, TimeUnit.SECONDS);
            secondResult.get(40, TimeUnit.SECONDS);
        }
    }

    private void assertConcurrentAlertResult(StoreFixture store, long item, long quantity,
                                             long expectedMovementCount, String type) {
        assertThat(balanceValue(item, "quantity")).isEqualTo(quantity);
        assertThat(movementCount(item)).isEqualTo(expectedMovementCount);
        assertThat(stockAlertCount(store.storeId(), item, type)).isEqualTo(1);
    }

    private long stockAlertCount(long storeId, long itemId) {
        return stockAlertCount(storeId, itemId, "STOCK_SHORTAGE");
    }

    private long stockAlertCount(long storeId, long itemId, String type) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM notification
                WHERE store_id = ? AND item_id = ? AND type_code = ? AND header_visible = TRUE
                """, Long.class, storeId, itemId, type);
    }

    private long issueMovementCount(long itemId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM stock_movement m JOIN stock_balance b ON b.id = m.stock_balance_id
                WHERE b.item_id = ? AND m.movement_type IN ('CONSUMPTION_ISSUE', 'OTHER_ISSUE')
                """, Long.class, itemId);
    }

    private StoreFixture createStore() {
        String email = UUID.randomUUID() + "@example.test";
        jdbc.update("""
                INSERT INTO owner (id, email, signup_method, password_hash, display_name, created_at, updated_at)
                VALUES (?, ?, 'EMAIL', 'test-hash', '재고 테스트 점주', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, OwnerFixture.nextId(jdbc), email);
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
