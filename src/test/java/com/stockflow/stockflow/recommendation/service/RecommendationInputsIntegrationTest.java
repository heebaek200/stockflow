package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.security.AccessTokens;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.inventory.enums.BusinessDayType;
import com.stockflow.stockflow.recommendation.AreaUsageReferenceFixture;
import com.stockflow.stockflow.recommendation.dto.RecommendationRequest;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse;
import com.stockflow.stockflow.recommendation.entity.AreaUsageReference;
import com.stockflow.stockflow.recommendation.enums.RecommendationDataSource;
import com.stockflow.stockflow.recommendation.enums.RecommendationWarning;
import com.stockflow.stockflow.recommendation.repository.RecommendationSnapshotRepository;
import com.stockflow.stockflow.recommendation.service.RecommendationExecutionService.Rules;
import com.stockflow.stockflow.recommendation.service.RecommendationSettings.ItemMapping;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.test.context.transaction.BeforeTransaction;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** 공통 인가와 실제 추천 조회를 함께 실행해 점포·품목 범위와 설정 기본값을 확인한다. */
@SpringBootTest(properties = "stockflow.ai.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
@Transactional
class RecommendationInputsIntegrationTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 14);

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
    @MockitoBean private ChatModel model;
    @Autowired private ObjectMapper mapper;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private RecommendationInputs inputs;
    @Autowired private RecommendationAreaLookup areaLookup;
    @Autowired private RecommendationForecastSelector selector;
    @Autowired private RecommendationService service;
    @Autowired private RecommendationExecutionService execution;
    @Autowired private RecommendationSnapshotRepository snapshots;
    @Autowired private RecommendationExplanationWriter explanationWriter;
    @Autowired private RecommendationSettings configuration;
    @Autowired private Clock clock;
    @Autowired private MockMvc mvc;
    @Autowired private LoginSessions sessions;
    @Autowired private AccessTokens tokens;
    @Autowired private EntityManager entityManager;
    @Autowired private ItemReorderSettingService settings;
    private long ownerId;
    private long storeId;
    private long otherStoreId;

    /** 인가 서비스가 별도 트랜잭션에서 읽는 점포와 이용권만 먼저 커밋한다. */
    @BeforeTransaction
    void prepareScope() {
        String key = UUID.randomUUID().toString();
        String email = key + "@example.test";
        jdbc.update("""
                INSERT INTO owner(email,signup_method,password_hash,display_name,created_at,updated_at)
                VALUES (?,'EMAIL','unused','추천 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """, email);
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

    /** 마감한 무소비 7일과 실입고 10건이면 권장량 0도 정상 저장한다. */
    @Test
    void postStoresZeroQuantityAndReturnsCreatedAtBothThresholds() throws Exception {
        long itemId = createItem(storeId);
        prepareStoreHistory(itemId);
        assertZeroRecommendation(itemId, TODAY);
    }

    /** 64비트 최대 최소주문량을 짝수로 올리면 저장할 수 없다. 실제 재고와 이력은 그대로 유지한다. */
    @Test
    void postReturnsNoneWhenOrderMultipleExceedsLongRange() throws Exception {
        long itemId = createItem(storeId);
        prepareStoreHistory(itemId);
        addPeriodSettings(itemId, 7, 0);
        jdbc.update("UPDATE item_reorder_setting SET minimum_order_quantity=?,order_multiple=2 WHERE item_id=?",
                Long.MAX_VALUE, itemId);
        // 최근 7일의 판매 7개로 하루 평균 1개, 커버 7일 수요 7개가 현재고 5개를 초과한다.
        jdbc.update("""
                INSERT INTO stock_movement(stock_balance_id,balance_version,movement_type,quantity_before,
                    quantity_delta,quantity_after,business_date,occurred_at,actor_type,actor_owner_id)
                SELECT id,version,'SALE',12,-7,5,?,?,'OWNER',? FROM stock_balance WHERE item_id=?
                """, TODAY.minusDays(1), TODAY.minusDays(1).atTime(3, 0), ownerId, itemId);

        postRecommendation(storeId, requestBody(itemId))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.sourceType").value("NONE"))
                .andExpect(jsonPath("$.data.explanation").value(org.hamcrest.Matchers.containsString("수량 범위")))
                .andExpect(jsonPath("$.data.id").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.recommendedQuantity").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.calculation").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.dayTypeDemands").isEmpty());
        assertNoSnapshot(itemId);
        assertThat(jdbc.queryForObject("SELECT quantity FROM stock_balance WHERE item_id=?",
                Long.class, itemId)).isEqualTo(5L);
    }

    /** 입고일 포함 7일이 12월 31일에 끝나면 저장하고 하루만 넘어가도 저장하지 않는다. */
    @Test
    void coverageEndsOnLastSupportedDayOrOneDayLater() throws Exception {
        long itemId = createItem(storeId);
        prepareStoreHistory(itemId);
        assertCalendarUnavailable(itemId, LocalDate.of(2027, 12, 26));
        assertZeroRecommendation(itemId, LocalDate.of(2027, 12, 25));
    }

    /** 오늘 판매분은 현재고에 이미 반영됐다. 미마감일에는 남은 예상량만 차감한다. */
    @Test
    void deductsOnlyRemainingDemandUntilClosedAndRestoresItWhenReopened() throws Exception {
        long itemId = prepareFivePerDay(3);
        LocalDate tomorrow = TODAY.plusDays(1);
        // 오늘 예상 5개 중 3개 판매. 내일 입고 시 남은 2개, 당일 입고 시 0개를 차감한다.
        assertArrivalStock(itemId, tomorrow, 15, 12);
        assertArrivalStock(itemId, TODAY, 17, 0);
        setTodayClosed(true);
        assertArrivalStock(itemId, tomorrow, 17, 0);
        assertArrivalStock(itemId, TODAY, 17, 0);
        setTodayClosed(false);
        assertArrivalStock(itemId, tomorrow, 15, 12);
    }

    /** 오늘 예상량을 모두 판매한 뒤 마감하면 현재고 17개로 내일의 필요량을 충족한다. */
    @Test
    void closedDayDoesNotDoubleCountTodaysSales() throws Exception {
        long itemId = prepareFivePerDay(5);
        setTodayClosed(true);
        assertArrivalStock(itemId, TODAY.plusDays(1), 17, 0);
    }

    /** 점주가 마감 상태를 변경한 후 다음 추천 요청에서 저장된 상태를 다시 읽게 한다. */
    private void setTodayClosed(boolean closed) throws Exception {
        AccountPrincipal principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        try {
            mvc.perform(put("/api/stores/{storeId}/usage-days/{businessDate}/closure", storeId, TODAY)
                            .header("Authorization", "Bearer " + tokens.issue(principal).accessToken())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"closed\":%s}".formatted(closed)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.closed").value(closed));
            // MockMvc 요청들이 한 테스트 트랜잭션을 공유하므로 이전 영속 객체를 재사용하지 않는다.
            entityManager.flush();
            entityManager.clear();
        } finally {
            sessions.revoke(principal);
        }
    }

    /** 오늘 초과 판매한 3개로 내일 예상 소모량 5개를 줄이지 않는다. */
    @Test
    void excessSalesTodayDoNotOffsetTomorrow() throws Exception {
        long itemId = prepareFivePerDay(8);
        assertArrivalStock(itemId, TODAY.plusDays(2), 12, 12);
    }

    /** 어제까지 7일 동안 총 35개를 판매하고 오늘 판매 후 현재고를 17개로 맞춘다. */
    private long prepareFivePerDay(int soldToday) {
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

    /** 오늘의 입력 상태가 어제까지의 관측 일수와 커버 기간 안전재고를 바꾸지 않아야 한다. */
    private void assertArrivalStock(long itemId, LocalDate arrival, int available, int quantity) throws Exception {
        postRecommendation(storeId, requestBody(itemId, arrival))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.calculation.observedDays").value(7))
                .andExpect(jsonPath("$.data.calculation.expectedAvailableStock").value(available))
                .andExpect(jsonPath("$.data.recommendedQuantity").value(quantity));
    }

    /** 고정 일평균을 쓰는 월평균 방식은 유통기한이 2028년까지 이어져도 계산한다. */
    @Test
    void monthlyHistoryAllowsLongShelfLife() throws Exception {
        long itemId = prepareFivePerDay(3);
        jdbc.update("UPDATE item_reorder_setting SET forecast_basis='MONTHLY_AVERAGE',shelf_life_days=730 WHERE item_id=?",
                itemId);
        assertArrivalStock(itemId, TODAY, 17, 0);
    }

    /** 상권 일평균 3,304.8g을 사용할 때 유통기한을 늘려도 권장량은 24,451g이다. */
    @Test
    void areaReferenceAllowsLongShelfLife() {
        long itemId = createItemWithTwoReferences();
        long referenceId = jdbc.queryForObject("""
                SELECT id FROM area_usage_reference WHERE area_code=? AND item_key='BEAN_ESPRESSO'
                    AND sales_band='TIER_MID' AND size_band='MEDIUM_STANDARD' AND average_daily_usage=3304.8
                """, Long.class, "TEST_REC52_" + storeId);
        RecommendationSettings settings = new RecommendationSettings(configuration.publicHolidays(),
                List.of(new ItemMapping(storeId, itemId, "BEAN_ESPRESSO", referenceId)));
        jdbc.update("""
                INSERT INTO item_reorder_setting(item_id,lookback_days,coverage_days,shelf_life_days,
                    forecast_basis,safety_stock_basis,safety_stock_rate,minimum_order_quantity,order_multiple,
                    created_at,updated_at)
                VALUES (?,28,7,730,'DAILY_AVERAGE','DAILY_CONSUMPTION_PERCENT',0.4,1,1,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """, itemId);
        RecommendationResponse result = execution.recommend(owner(), storeId,
                new RecommendationRequest(itemId, TODAY), new RecommendationRules(settings, storeId, itemId));
        assertThat(result.sourceType()).isEqualTo(RecommendationDataSource.AREA_REFERENCE);
        assertThat(result.recommendedQuantity()).isEqualTo(24451L);
        entityManager.flush();
        assertThat(snapshotCount(result.id())).isOne();
    }

    /** 커버 기간은 7일이지만 유통기한의 마지막 날은 다음 연도다. */
    @Test
    void shelfLifeExtendingBeyondCalendarPreventsSaving() throws Exception {
        long itemId = createItem(storeId);
        prepareStoreHistory(itemId);
        addPeriodSettings(itemId, 8, 0);
        assertCalendarUnavailable(itemId, LocalDate.of(2027, 12, 25));
    }

    /** 납품 기간은 입고일이 아닌 한국 업무일 오늘부터 계산한다. */
    @Test
    void leadTimeExtendingBeyondCalendarPreventsSaving() throws Exception {
        long itemId = createItem(storeId);
        prepareStoreHistory(itemId);
        long days = LocalDate.of(2028, 1, 1).toEpochDay() - TODAY.toEpochDay() + 1;
        addPeriodSettings(itemId, 1, Math.toIntExact(days));
        assertCalendarUnavailable(itemId, TODAY);
    }

    /** 당일 입고와 7일 커버가 모두 가능해도 다음 달 수요가 2028년이면 산출하지 않는다. */
    @Test
    void nextMonthOutsideCalendarPreventsSaving() {
        long itemId = createItem(storeId);
        LocalDate december = LocalDate.of(2027, 12, 1);
        Clock decemberClock = Clock.fixed(december.atStartOfDay().toInstant(ZoneOffset.ofHours(9)), ZoneOffset.UTC);
        RecommendationExecutionService decemberService = new RecommendationExecutionService(
                decemberClock, inputs, selector, service, configuration);
        RecommendationResponse result = decemberService.recommend(
                owner(), storeId, new RecommendationRequest(itemId, december));
        assertThat(result.targetMonth()).isEqualTo("2028-01");
        assertThat(result.sourceType()).isEqualTo(RecommendationDataSource.NONE);
        assertThat(result.explanation()).contains("공휴일");
        assertThat(result.id()).isNull();
        assertNoSnapshot(itemId);
    }

    private void addPeriodSettings(long itemId, int shelfLife, int leadTime) {
        jdbc.update("""
                INSERT INTO item_reorder_setting(item_id,lookback_days,coverage_days,lead_time_days,
                    shelf_life_days,forecast_basis,safety_stock_basis,safety_stock_rate,
                    minimum_order_quantity,order_multiple,created_at,updated_at)
                VALUES (?,28,7,?,?,'DAILY_AVERAGE','LEAD_TIME_CONSUMPTION_PERCENT',
                    0.75,1,1,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """, itemId, leadTime, shelfLife);
    }

    private void assertCalendarUnavailable(long itemId, LocalDate arrival) throws Exception {
        postRecommendation(storeId, requestBody(itemId, arrival))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.sourceType").value("NONE"))
                .andExpect(jsonPath("$.data.explanation").value(org.hamcrest.Matchers.containsString("공휴일")))
                .andExpect(jsonPath("$.data.id").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.recommendedQuantity").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.calculation").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.dayTypeDemands").isEmpty());
        assertNoSnapshot(itemId);
    }

    private void assertNoSnapshot(long itemId) {
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recommendation_snapshot WHERE item_id=?",
                Long.class, itemId)).isZero();
    }

    /** 다른 근거가 부족해 결과가 NONE이 되는 경우를 배제하기 위해 두 경계를 모두 충족시킨다. */
    private void prepareStoreHistory(long itemId) {
        prepareStoreHistory(storeId, itemId);
    }

    private void prepareStoreHistory(long targetStore, long itemId) {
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

    private void assertZeroRecommendation(long itemId, LocalDate arrival) throws Exception {
        postRecommendation(storeId, requestBody(itemId, arrival))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.data.sourceType").value("STORE_HISTORY"))
                .andExpect(jsonPath("$.data.calculation.observedDays").value(7))
                .andExpect(jsonPath("$.data.calculation.receiptCount").value(10))
                .andExpect(jsonPath("$.data.recommendedQuantity").value(0))
                .andExpect(jsonPath("$.data.id").isNumber());
        entityManager.flush();
        assertThat(jdbc.queryForList("SELECT recommended_quantity FROM recommendation_snapshot WHERE item_id=?",
                Long.class, itemId)).containsExactly(0L);
    }

    /** 추천 커밋 후 다른 트랜잭션에서 0개 추천의 설명만 최초 한 번 저장한다. */
    @Test
    void explanationWriterCommitsIndependentlyAndChecksStore() {
        RecommendationResponse result = committedRecommendation();
        try {
            assertThat(result.recommendedQuantity()).isZero();
            assertThat(explanationWriter.save(owner(), storeId, result, "  ")).isFalse();
            assertThat(explanationWriter.save(owner(), otherStoreId, result, "다른 점포")).isFalse();
            AccountPrincipal staff = new AccountPrincipal(ownerId, AccountRole.STAFF, "test");
            assertThat(assertThrows(BusinessException.class,
                    () -> explanationWriter.save(staff, storeId, result, "점원")).code())
                    .isEqualTo(ErrorCode.ACCESS_DENIED);

            String explanation = "추가 발주가 필요하지 않습니다.";
            assertThat(explanationWriter.save(owner(), storeId, result, explanation)).isTrue();
            assertThat(explanationWriter.save(owner(), storeId, result, "중복")).isFalse();
            // 테스트의 외부 트랜잭션이 끝나기 전에도 별도 조회에서 커밋된 설명이 보여야 한다.
            String saved = independentTransaction().execute(status -> jdbc.queryForObject(
                    "SELECT ai_explanation FROM recommendation_snapshot WHERE id=?", String.class, result.id()));
            assertThat(saved).isEqualTo(explanation);
        } finally {
            removeCommittedRecommendation(result.itemId());
        }
    }

    /** 추천 산정 이후 이용권이 만료되면 설명 저장만 거절하고 원본 추천은 유지한다. */
    @Test
    void explanationWriterRejectsExpiredEntitlementAfterCalculation() {
        RecommendationResponse result = committedRecommendation();
        try {
            expireEntitlement();
            assertThat(assertThrows(BusinessException.class,
                    () -> explanationWriter.save(owner(), storeId, result, "권한 만료")).code())
                    .isEqualTo(ErrorCode.ENTITLEMENT_REQUIRED);
            Long preserved = independentTransaction().execute(status -> jdbc.queryForObject("""
                    SELECT COUNT(*) FROM recommendation_snapshot
                    WHERE id=? AND recommended_quantity=? AND ai_explanation IS NULL
                        AND result_details->>'$.explanation'=?
                    """, Long.class, result.id(), result.recommendedQuantity(), result.explanation()));
            assertThat(preserved).isOne();
        } finally {
            removeCommittedRecommendation(result.itemId());
        }
    }

    private TransactionTemplate independentTransaction() {
        TransactionTemplate template = new TransactionTemplate(transactions);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    /** 설명 저장 트랜잭션에서 읽을 수 있도록 테스트용 추천을 먼저 확정한다. */
    private RecommendationResponse committedRecommendation() {
        return independentTransaction().execute(status -> {
            long itemId = createItem(storeId);
            prepareStoreHistory(itemId);
            return execution.recommend(owner(), storeId, new RecommendationRequest(itemId, TODAY));
        });
    }

    /** 테스트 롤백 범위 밖에 생성한 해당 테스트 점포의 데이터만 외래 키 순서에 맞춰 정리한다. */
    private void removeCommittedRecommendation(long itemId) {
        independentTransaction().executeWithoutResult(status -> {
            jdbc.update("DELETE FROM recommendation_snapshot WHERE item_id=?", itemId);
            jdbc.update("DELETE FROM stock_receipt_line WHERE item_id=?", itemId);
            jdbc.update("DELETE FROM stock_receipt WHERE store_id=?", storeId);
            jdbc.update("DELETE FROM store_usage_day WHERE store_id=?", storeId);
            jdbc.update("DELETE FROM stock_balance WHERE item_id=?", itemId);
            jdbc.update("DELETE FROM item WHERE id=? AND store_id=?", itemId, storeId);
        });
    }

    /** 인증된 POST 응답과 별도 트랜잭션으로 저장된 설명을 실제 MySQL에서 대조한다. */
    @ParameterizedTest
    @ValueSource(strings = {"success", "mismatch", "timeout"})
    void postPersistsOnlyVerifiedExplanation(String scenario) throws Exception {
        // 테스트의 자동 롤백 트랜잭션 안에서는 외부 호출을 생략하므로 먼저 종료한다.
        TestTransaction.end();
        long itemId = independentTransaction().execute(status -> {
            long id = createItem(storeId);
            prepareStoreHistory(id);
            return id;
        });
        try {
            when(model.call(any(Prompt.class))).thenAnswer(invocation -> {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
                if ("timeout".equals(scenario)) {
                    throw new IllegalStateException(new java.util.concurrent.TimeoutException());
                }
                // 수량이 0인 정상 추천에서 모델이 12개로 바꾼 경우 설명만 폐기한다.
                String json = """
                        {"recommendedQuantity":%d,"unit":"EA","sourceType":"STORE_HISTORY","warnings":[],
                         "parts":["RESULT","SOURCE","DEMAND","AVAILABLE_STOCK","SAFETY_STOCK"]}
                        """.formatted("mismatch".equals(scenario) ? 12 : 0);
                return new ChatResponse(List.of(new Generation(new AssistantMessage(json))));
            });
            byte[] body = postRecommendation(storeId, requestBody(itemId))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.recommendedQuantity").value(0))
                    .andExpect(jsonPath("$.data.sourceType").value("STORE_HISTORY"))
                    .andExpect(jsonPath("$.data.explanation").isNotEmpty())
                    .andExpect(jsonPath("$.data.aiExplanation").hasJsonPath())
                    .andReturn().getResponse().getContentAsByteArray();
            org.mockito.Mockito.verify(model).call(any(Prompt.class));
            JsonNode data = mapper.readTree(body).get("data");
            if ("success".equals(scenario)) {
                assertThat(data.get("aiExplanation").stringValue())
                        .startsWith("현재 추가 발주가 필요하지 않습니다.");
            } else {
                assertThat(data.get("aiExplanation").isNull()).isTrue();
            }
            // MySQL의 NULL 안전 비교로 실패 시 DB에도 설명이 없는지 확인한다.
            assertThat(jdbc.queryForObject("""
                    SELECT COUNT(*) FROM recommendation_snapshot
                    WHERE id=? AND item_id=? AND recommended_quantity=0
                      AND result_details->>'$.explanation'=? AND ai_explanation <=> ?
                    """, Long.class, data.get("id").asLong(), itemId, data.get("explanation").stringValue(),
                    data.get("aiExplanation").isNull() ? null : data.get("aiExplanation").stringValue())).isOne();
        } finally {
            removeCommittedRecommendation(itemId);
        }
    }

    /** AI 호출 전 추천이 커밋되고, 설명 저장 실패 시에도 기본 결과가 남는지 확인한다. */
    @ParameterizedTest
    @ValueSource(strings = {"success", "timeout", "invalid", "expired"})
    void facadeKeepsCommittedRecommendation(String scenario) {
        // 실제 HTTP 요청처럼 외부 테스트 트랜잭션 없이 추천 서비스를 호출한다.
        TestTransaction.end();
        long itemId = independentTransaction().execute(status -> {
            long id = createItem(storeId);
            prepareStoreHistory(id);
            return id;
        });
        try {
            RecommendationAiClient client = mock(RecommendationAiClient.class);
            String explanation = "추가 발주가 필요하지 않습니다.";
            when(client.explain(org.mockito.ArgumentMatchers.eq(storeId), any())).thenAnswer(invocation -> {
                // 모델을 기다리는 동안 DB 트랜잭션을 유지하지 않는다.
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
                assertThat(jdbc.queryForObject("""
                        SELECT COUNT(*) FROM recommendation_snapshot
                        WHERE item_id=? AND recommended_quantity=0 AND ai_explanation IS NULL
                        """, Long.class, itemId)).isOne();
                if ("expired".equals(scenario)) {
                    // 응답을 기다리는 사이에 권한이 사라지면 별도 저장이 거부돼야 한다.
                    expireEntitlement();
                }
                if ("timeout".equals(scenario)) {
                    throw new IllegalStateException("mock timeout");
                }
                return "invalid".equals(scenario) ? null : explanation;
            });
            RecommendationFacade facade = new RecommendationFacade(execution, client, explanationWriter);
            RecommendationResponse result = facade.recommend(owner(), storeId,
                    new RecommendationRequest(itemId, TODAY));
            org.mockito.Mockito.verify(client).explain(org.mockito.ArgumentMatchers.eq(storeId), any());
            String expected = "success".equals(scenario) ? explanation : null;
            assertThat(result.aiExplanation()).isEqualTo(expected);
            assertThat(result.recommendedQuantity()).isZero();
            assertThat(result.explanation()).isNotBlank();
            // 응답과 실제 DB의 최초 수량, 기본 근거, 선택적 설명을 비교한다.
            assertThat(jdbc.queryForObject("""
                    SELECT COUNT(*) FROM recommendation_snapshot
                    WHERE id=? AND item_id=? AND recommended_quantity=0
                      AND result_details->>'$.explanation'=? AND ai_explanation <=> ?
                    """, Long.class, result.id(), itemId, result.explanation(), expected)).isOne();
        } finally {
            removeCommittedRecommendation(itemId);
        }
    }

    /** 점주, 점포, 품목, 스냅샷 중 하나라도 다르면 설명을 기록할 수 없다. */
    @Test
    void rejectsMismatchedExplanationScope() {
        long itemId = createItem(storeId);
        long otherItemId = createItem(otherStoreId);
        prepareStoreHistory(itemId);
        prepareStoreHistory(otherStoreId, otherItemId);
        long id = execution.recommend(owner(), storeId, new RecommendationRequest(itemId, TODAY)).id();
        long otherId = execution.recommend(owner(), otherStoreId, new RecommendationRequest(otherItemId, TODAY)).id();
        entityManager.flush();

        // 같은 점주의 실제 두 점포 ID를 교차해도 다른 점포의 추천을 갱신할 수 없다.
        assertThat(snapshots.saveAiExplanation(id, itemId, storeId, ownerId + 1, "wrong owner")).isZero();
        assertThat(snapshots.saveAiExplanation(id, itemId, otherStoreId, ownerId, "wrong store")).isZero();
        assertThat(snapshots.saveAiExplanation(id, otherItemId, storeId, ownerId, "wrong item")).isZero();
        assertThat(snapshots.saveAiExplanation(otherId, itemId, storeId, ownerId, "wrong snapshot")).isZero();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM recommendation_snapshot
                WHERE id IN (?,?) AND ai_explanation IS NULL
                """, Long.class, id, otherId)).isEqualTo(2L);
    }

    /** 설명을 한 번만 저장하고 기존 서버 계산값과 기본 설명을 그대로 보존한다. */
    @ParameterizedTest(name = "설명 저장 전 생성 엔티티 분리 = {0}")
    @ValueSource(booleans = {true, false})
    void savesOnlyFirstExplanationWithoutChangingSnapshotFacts(boolean detachBeforeSaving) {
        long itemId = prepareFivePerDay(3);
        long id = execution.recommend(owner(), storeId, new RecommendationRequest(itemId, TODAY.plusDays(1))).id();
        entityManager.flush();
        // 생성 당시의 영속 객체가 남아 있어도 후속 갱신에서 최초 설명이 지워지면 안 된다.
        if (detachBeforeSaving) {
            entityManager.clear();
        }
        // JSON을 문자열로 읽어 수량·출처·근거·경고·기본 설명 전체를 갱신 전후로 비교한다.
        String facts = """
                SELECT recommended_quantity, source_type, CAST(calculation_input AS CHAR) AS inputs,
                       CAST(result_details AS CHAR) AS details
                FROM recommendation_snapshot WHERE id=?
                """;
        Map<String, Object> before = jdbc.queryForMap(facts, id);
        String explanation = "예상 소비량과 안전재고를 반영한 추가 발주량입니다.";
        assertThat(snapshots.saveAiExplanation(id, itemId, storeId, ownerId, explanation)).isOne();
        assertThat(jdbc.queryForObject("SELECT ai_explanation FROM recommendation_snapshot WHERE id=?",
                String.class, id)).isEqualTo(explanation);
        assertThat(snapshots.saveAiExplanation(id, itemId, storeId, ownerId, "overwrite")).isZero();

        // 벌크 갱신 전에 읽은 엔티티가 아닌 DB의 저장 결과를 검증한다.
        entityManager.clear();
        assertThat(snapshots.findById(id).orElseThrow().getAiExplanation()).isEqualTo(explanation);
        assertThat(jdbc.queryForMap(facts, id)).isEqualTo(before);
    }

    /** AI를 연결하지 않은 환경에서도 기본 설명은 저장하고 다른 점포의 설명은 재사용하지 않는다. */
    @Test
    void defaultExplanationStaysWithinTheRequestedStore() throws Exception {
        // 같은 점주가 두 점포에서 같은 이름의 품목을 관리한다.
        long otherItem = createItem(otherStoreId);
        long itemId = createItem(storeId);
        prepareStoreHistory(itemId);
        prepareStoreHistory(otherStoreId, otherItem);
        // 다른 점포의 실제 추천 이력에만 식별 가능한 설명을 남긴다.
        postRecommendation(otherStoreId, requestBody(otherItem, TODAY))
                .andExpect(status().isCreated());
        entityManager.flush();
        assertThat(jdbc.update("UPDATE recommendation_snapshot SET ai_explanation=? WHERE item_id=?",
                "OTHER_STORE_ONLY", otherItem)).isOne();
        entityManager.clear();

        postRecommendation(storeId, requestBody(itemId, TODAY.plusDays(1)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.recommendedQuantity").value(0))
                .andExpect(jsonPath("$.data.explanation").isNotEmpty())
                .andExpect(jsonPath("$.data.aiExplanation").hasJsonPath())
                .andExpect(jsonPath("$.data.aiExplanation").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("OTHER_STORE_ONLY"))));
        entityManager.flush();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM recommendation_snapshot
                WHERE item_id=? AND ai_explanation IS NULL
                    AND CHAR_LENGTH(result_details->>'$.explanation') > 0
                """, Long.class, itemId)).isOne();
        assertThat(jdbc.queryForObject("SELECT ai_explanation FROM recommendation_snapshot WHERE item_id=?",
                String.class, otherItem)).isEqualTo("OTHER_STORE_ONLY");
    }

    /** 산출 불가는 필수 nullable 필드를 실제 null로 반환하고 스냅샷을 남기지 않는다. */
    @Test
    void postReturnsOkWithoutSnapshotWhenEvidenceIsMissing() throws Exception {
        long itemId = createItem(storeId);
        postRecommendation(storeId, requestBody(itemId))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.sourceType").value("NONE"))
                .andExpect(jsonPath("$.data.aiExplanation").hasJsonPath())
                .andExpect(jsonPath("$.data.aiExplanation").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.id").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.recommendedQuantity").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.calculation").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.dayTypeDemands").isEmpty())
                .andExpect(jsonPath("$.data.explanation").isNotEmpty());
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recommendation_snapshot WHERE item_id=?",
                Long.class, itemId)).isZero();
    }

    @Test
    void postRejectsInvalidPathTypeAndNonexistentDate() throws Exception {
        postRecommendation(0, requestBody(1)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("storeId"));
        postRecommendation(storeId, """
                {"itemId":"1","expectedReceiptOn":"2028-02-29"}
                """).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        postRecommendation(storeId, """
                {"itemId":1,"expectedReceiptOn":"2027-02-29"}
                """).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("expectedReceiptOn"));
    }

    @Test
    void postRejectsAnonymousRequestAndHidesAnotherStoresItem() throws Exception {
        String body = requestBody(createItem(otherStoreId));
        mvc.perform(post("/api/stores/{storeId}/recommendations", storeId)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        postRecommendation(storeId, body).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    /** 대시보드와 입고 정정 권한이 있어도 소속 점원은 추천을 산출할 수 없다. */
    @Test
    void postRejectsAssignedStaffWithOtherPermissions() throws Exception {
        String login = UUID.randomUUID().toString();
        // 인증 필터가 별도 트랜잭션에서 점원 계정과 배정을 조회할 수 있게 한다.
        TransactionTemplate setup = new TransactionTemplate(transactions);
        setup.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        long staffId = setup.execute(status -> {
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
        long itemId = createItem(storeId);
        AccountPrincipal staff = sessions.start(staffId, AccountRole.STAFF).principal();
        try {
            mvc.perform(post("/api/stores/{storeId}/recommendations", storeId)
                            .header("Authorization", "Bearer " + tokens.issue(staff).accessToken())
                            .contentType(MediaType.APPLICATION_JSON).content(requestBody(itemId)))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        } finally {
            sessions.revoke(staff);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recommendation_snapshot WHERE item_id=?",
                Long.class, itemId)).isZero();
    }

    /** 점주라도 이용권이 만료되면 산출 불가 응답보다 권한 오류를 먼저 반환한다. */
    @Test
    void postRejectsExpiredOwnerBeforeSelectingEvidence() throws Exception {
        expireEntitlement();
        long itemId = createItem(storeId);
        postRecommendation(storeId, requestBody(itemId)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recommendation_snapshot WHERE item_id=?",
                Long.class, itemId)).isZero();
    }

    /** 근거가 부족해도 날짜 검증이 먼저 적용되어 어제 요청은 200이나 500으로 처리되지 않는다. */
    @Test
    void postRejectsYesterdayAtKoreanMidnightWithoutSaving() throws Exception {
        long itemId = createItem(storeId);
        postRecommendation(storeId, """
                {"itemId":%d,"expectedReceiptOn":"%s"}
                """.formatted(itemId, TODAY.minusDays(1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("expectedReceiptOn"))
                .andExpect(jsonPath("$.errors[0].code").value("OUT_OF_RANGE"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recommendation_snapshot WHERE item_id=?",
                Long.class, itemId)).isZero();
    }

    /** 내일 입고 요청은 날짜 검사를 통과한 뒤 근거 부족으로 정상 응답한다. */
    @Test
    void postAcceptsTomorrowAtKoreanMidnight() throws Exception {
        long itemId = createItem(storeId);
        postRecommendation(storeId, """
                {"itemId":%d,"expectedReceiptOn":"%s"}
                """.formatted(itemId, TODAY.plusDays(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.expectedReceiptOn").value(TODAY.plusDays(1).toString()))
                .andExpect(jsonPath("$.data.sourceType").value("NONE"));
    }

    private String requestBody(long itemId) {
        return requestBody(itemId, TODAY);
    }

    private String requestBody(long itemId, LocalDate arrival) {
        return """
                {"itemId":%d,"expectedReceiptOn":"%s"}
                """.formatted(itemId, arrival);
    }

    /** 실제 세션과 JWT로 인증 필터를 통과하고 요청 완료 후 Redis 세션을 정리한다. */
    private ResultActions postRecommendation(long targetStore, String body) throws Exception {
        AccountPrincipal principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        try {
            return mvc.perform(post("/api/stores/{storeId}/recommendations", targetStore)
                    .header("Authorization", "Bearer " + tokens.issue(principal).accessToken())
                    .contentType(MediaType.APPLICATION_JSON).content(body));
        } finally {
            sessions.revoke(principal);
        }
    }

    /** 테스트 트랜잭션을 중단해 실행 서비스가 직접 트랜잭션을 여는지 확인한다. */
    @Test
    void executionRejectsStaffBeforeResolvingRules() {
        Rules rules = mock(Rules.class);
        AccountPrincipal staff = new AccountPrincipal(ownerId, AccountRole.STAFF, "test");
        TransactionTemplate suspended = new TransactionTemplate(transactions);
        suspended.setPropagationBehavior(TransactionDefinition.PROPAGATION_NOT_SUPPORTED);
        suspended.executeWithoutResult(status -> {
            BusinessException error = assertThrows(BusinessException.class,
                    () -> execution.recommend(staff, storeId, new RecommendationRequest(1, TODAY), rules));
            assertThat(error.code()).isEqualTo(ErrorCode.ACCESS_DENIED);
        });
        verifyNoInteractions(rules);
    }

    /** 근거가 없을 때는 권장량 0과 구분하고 DB에도 추천 결과를 남기지 않는다. */
    @Test
    void executionReturnsNoneWithoutSavingWhenBothSourcesAreMissing() {
        long itemId = createItem(storeId);
        Rules rules = mock(Rules.class);
        when(rules.publicHolidays(any(), any(), any())).thenReturn(Set.of());
        RecommendationResponse result = execution.recommend(
                owner(), storeId, new RecommendationRequest(itemId, TODAY), rules);

        assertThat(result.sourceType()).isEqualTo(RecommendationDataSource.NONE);
        assertThat(result.id()).isNull();
        assertThat(result.recommendedQuantity()).isNull();
        assertThat(result.calculation()).isNull();
        assertThat(result.dayTypeDemands()).isEmpty();
        assertThat(result.explanation()).isNotBlank();
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recommendation_snapshot WHERE item_id=?",
                Long.class, itemId)).isZero();
    }

    /** 테스트 전용 상권 자료로 부족 경고와 가용재고 하한, 실제 재고 보존을 함께 확인한다. */
    @Test
    void executionSavesAreaEstimateWithoutChangingStock() {
        long itemId = createItem(storeId);
        String area = "TEST_REC52_" + storeId;
        AreaUsageReferenceFixture.insert(jdbc, area);
        jdbc.update("UPDATE store SET area_code=?, sales_band='TIER_MID', size_band='MEDIUM_STANDARD' WHERE id=?",
                area, storeId);
        jdbc.update("UPDATE item SET base_unit='G', item_kind='INGREDIENT' WHERE id=?", itemId);

        // 커버 기간 합계는 서비스에서 선택한 상권 자료의 실제 예측값을 사용한다.
        Rules rules = mock(Rules.class);
        when(rules.publicHolidays(any(), any(), any())).thenReturn(Set.of());
        when(rules.itemKey(storeId, itemId)).thenReturn("BEAN_ESPRESSO");
        when(rules.calculationBasis(any(), any(), any(), any())).thenAnswer(call -> {
            Function<LocalDate, Value> demand = call.getArgument(3);
            return RecommendationCalculationBasis.create(call.getArgument(0), call.getArgument(1),
                    call.getArgument(2), demand);
        });
        RecommendationResponse result = execution.recommend(
                owner(), storeId, new RecommendationRequest(itemId, TODAY.plusDays(1)), rules);

        // 3304.8 × 7 + 3304.8 × 0.4 - 0 = 24455.52. 입고 전 부족분은 이월하지 않는다.
        assertThat(result.recommendedQuantity()).isEqualTo(24456L);
        assertThat(result.sourceType()).isEqualTo(RecommendationDataSource.AREA_REFERENCE);
        assertThat(result.calculation().expectedAvailableStock()).isZero();
        assertThat(result.warnings()).contains(RecommendationWarning.AREA_ESTIMATE,
                RecommendationWarning.PRE_RECEIPT_SHORTAGE);
        entityManager.flush();
        assertThat(jdbc.queryForObject(
                "SELECT recommended_quantity FROM recommendation_snapshot WHERE id=? AND item_id=?",
                Long.class, result.id(), itemId)).isEqualTo(result.recommendedQuantity());
        assertThat(jdbc.queryForObject("SELECT quantity FROM stock_balance WHERE item_id=?",
                Long.class, itemId)).isEqualTo(5L);
    }

    /** 같은 비교 조건이라도 출처가 다르면 서버가 선정한 자료의 수량과 출처를 함께 기록한다. */
    @Test
    void executionUsesOnlyTheSelectedReferenceAmongMatchingSources() {
        long itemId = createItemWithTwoReferences();
        long selectedId = jdbc.queryForObject("""
                SELECT id FROM area_usage_reference WHERE area_code=? AND source_key='TEST_SELECTED'
                """, Long.class, "TEST_REC52_" + storeId);
        Rules rules = referenceRules(itemId, selectedId);
        when(rules.calculationBasis(any(), any(), any(), any())).thenAnswer(call -> {
            Function<LocalDate, Value> demand = call.getArgument(3);
            return RecommendationCalculationBasis.create(call.getArgument(0), call.getArgument(1),
                    call.getArgument(2), demand);
        });

        RecommendationResponse result = execution.recommend(
                owner(), storeId, new RecommendationRequest(itemId, TODAY), rules);

        // 선정한 일소모 5 × 7일 + 안전재고 2 - 현재고 5 = 32.
        assertThat(result.recommendedQuantity()).isEqualTo(32L);
        assertThat(result.calculation().sourceKey()).isEqualTo("TEST_SELECTED");
        entityManager.flush();
        assertThat(snapshotCount(result.id())).isOne();
    }

    /** DB에 존재하더라도 비교 대상이 아닌 다른 품목의 ID를 선정하면 저장을 거절한다. */
    @Test
    void executionRejectsReferenceOutsideTheMatchedCandidates() {
        long itemId = createItemWithTwoReferences();
        long milkId = jdbc.queryForObject("""
                SELECT id FROM area_usage_reference
                WHERE area_code=? AND item_key='MILK_WHITE' AND sales_band='TIER_MID'
                """, Long.class, "TEST_REC52_" + storeId);
        Rules rules = referenceRules(itemId, milkId);

        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> execution.recommend(owner(), storeId, new RecommendationRequest(itemId, TODAY), rules));
        assertThat(failure.getMessage()).contains("비교 대상");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recommendation_snapshot WHERE item_id=?",
                Long.class, itemId)).isZero();
    }

    /** 후보가 하나여도 지정 ID가 다른 품목의 자료라면 대체 저장하지 않는다. */
    @Test
    void configuredIdMustMatchEvenWhenOnlyOneReferenceRemains() {
        long itemId = createItemWithTwoReferences();
        String area = "TEST_REC52_" + storeId;
        assertThat(jdbc.update("DELETE FROM area_usage_reference WHERE area_code=? AND source_key='TEST_SELECTED'",
                area)).isOne();
        long milkId = jdbc.queryForObject("""
                SELECT id FROM area_usage_reference
                WHERE area_code=? AND item_key='MILK_WHITE' AND sales_band='TIER_MID'
                """, Long.class, area);
        RecommendationSettings config = new RecommendationSettings(Set.of(),
                List.of(new ItemMapping(storeId, itemId, "BEAN_ESPRESSO", milkId)));
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.ofHours(9)));
        RecommendationResponse result = execution.recommend(owner(), storeId,
                new RecommendationRequest(itemId, today), new RecommendationRules(config, storeId, itemId));

        assertThat(result.sourceType()).isEqualTo(RecommendationDataSource.NONE);
        assertThat(result.recommendedQuantity()).isNull();
        assertThat(result.id()).isNull();
        entityManager.flush();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recommendation_snapshot WHERE item_id=?",
                Long.class, itemId)).isZero();
    }

    /** 실제 Rules 구현으로 여러 후보 중 지정 자료를 사용하고 공휴일 수요를 별도로 합산한다. */
    @Test
    void configuredRulesSelectReferenceAndClassifyHoliday() {
        long itemId = createItemWithTwoReferences();
        long selectedId = jdbc.queryForObject("""
                SELECT id FROM area_usage_reference WHERE area_code=? AND source_key='TEST_SELECTED'
                """, Long.class, "TEST_REC52_" + storeId);
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.ofHours(9)));
        LocalDate holiday = today.plusMonths(1).withDayOfMonth(1);
        RecommendationSettings config = new RecommendationSettings(Set.of(holiday),
                List.of(new ItemMapping(storeId, itemId, "BEAN_ESPRESSO", selectedId)));
        RecommendationResponse result = execution.recommend(owner(), storeId,
                new RecommendationRequest(itemId, today.plusDays(2)), new RecommendationRules(config, storeId, itemId));

        // 이틀간 10개 소비 예상, 현재고 5이므로 가용재고는 0이다. 7일 수요 35 + 안전재고 2.
        assertThat(result.calculation().sourceKey()).isEqualTo("TEST_SELECTED");
        assertThat(result.calculation().expectedAvailableStock()).isZero();
        assertThat(result.recommendedQuantity()).isEqualTo(37L);
        assertThat(result.warnings()).contains(RecommendationWarning.PRE_RECEIPT_SHORTAGE);
        assertThat(result.dayTypeDemands()).filteredOn(day -> day.dayType() == BusinessDayType.PUBLIC_HOLIDAY)
                .singleElement().satisfies(day -> assertThat(day.estimatedQuantity()).isEqualByComparingTo("5"));
        entityManager.flush();
        assertThat(snapshotCount(result.id())).isOne();
    }

    /** 컨트롤러가 호출할 세 인자 진입점에서도 점원은 추천을 실행할 수 없다. */
    @Test
    void publicEntryRejectsStaffWithoutCallerSuppliedRules() {
        AccountPrincipal staff = new AccountPrincipal(ownerId, AccountRole.STAFF, "test");
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.ofHours(9)));
        BusinessException error = assertThrows(BusinessException.class,
                () -> execution.recommend(staff, storeId, new RecommendationRequest(1, today)));
        assertThat(error.code()).isEqualTo(ErrorCode.ACCESS_DENIED);
    }

    /** 시연 자료와 별개인 두 번째 원두 자료를 테스트 트랜잭션 안에만 추가한다. */
    private long createItemWithTwoReferences() {
        long itemId = createItem(storeId);
        String area = "TEST_REC52_" + storeId;
        AreaUsageReferenceFixture.insert(jdbc, area);
        jdbc.update("UPDATE store SET area_code=?, sales_band='TIER_MID', size_band='MEDIUM_STANDARD' WHERE id=?",
                area, storeId);
        jdbc.update("UPDATE item SET base_unit='G', item_kind='INGREDIENT' WHERE id=?", itemId);
        jdbc.update("""
                INSERT INTO area_usage_reference (area_code,sales_band,size_band,item_key,base_unit,
                    period_start,period_end,average_daily_usage,source_key,is_synthetic)
                VALUES (?,'TIER_MID','MEDIUM_STANDARD','BEAN_ESPRESSO','G',
                    '2026-11-01','2026-11-30',5,'TEST_SELECTED',TRUE)
                """, area);
        return itemId;
    }

    /** 실제 후보 조회는 유지하고 테스트에서만 선정 ID를 지정한다. */
    private Rules referenceRules(long itemId, long selectedId) {
        Rules rules = mock(Rules.class);
        when(rules.publicHolidays(any(), any(), any())).thenReturn(Set.of());
        when(rules.itemKey(storeId, itemId)).thenReturn("BEAN_ESPRESSO");
        when(rules.selectReference(any())).thenReturn(selectedId);
        return rules;
    }

    @Test
    void pendingOrderDoesNotChangeRecommendationOrOriginalReceiptCount() {
        String area = "TEST_REC52_" + storeId;
        AreaUsageReferenceFixture.insert(jdbc, area);
        jdbc.update("UPDATE store SET area_code=?, sales_band='TIER_MID', size_band='MEDIUM_STANDARD' WHERE id=?",
                area, storeId);
        long itemId = createItem(storeId);
        jdbc.update("UPDATE item SET name='원두', base_unit='G', item_kind='INGREDIENT' WHERE id=?", itemId);
        // 한국 1월 1일 0시의 추천은 UTC 12월 31일에 저장하고 2월을 계획한다.
        Clock clock = Clock.fixed(Instant.parse("2026-12-31T15:00:00.123456789Z"), ZoneOffset.UTC);
        RecommendationRun run = RecommendationRun.start(clock, LocalDate.of(2027, 1, 1));
        RecommendationResponse before = calculateAndSave(itemId, run);

        jdbc.update("""
                INSERT INTO supplier(owner_id,name,created_at,updated_at)
                VALUES (?,'발주 검증 거래처',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """, ownerId);
        jdbc.update("""
                INSERT INTO purchase_order(store_id,supplier_id,ordered_on,created_at,updated_at)
                SELECT ?,id,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6) FROM supplier WHERE owner_id=?
                """, storeId, run.today(), ownerId);
        assertThat(jdbc.update("""
                INSERT INTO purchase_order_line(purchase_order_id,item_id,quantity)
                SELECT id,?,100000 FROM purchase_order WHERE store_id=?
                """, itemId, storeId)).isEqualTo(1);
        entityManager.clear();
        RecommendationResponse after = calculateAndSave(itemId, run);

        // 기본값으로 3304.8 × 7 + 3304.8 × 0.4 - 5 = 24450.52, 단위 1로 올림한다.
        assertThat(before.recommendedQuantity()).isEqualTo(24451L);
        assertThat(after.recommendedQuantity()).isEqualTo(before.recommendedQuantity());
        assertThat(after.calculation().receiptCount()).isZero();
        assertThat(after.calculation().currentStock()).isEqualTo(5);
        assertThat(after.targetMonth()).isEqualTo("2027-02");
        assertThat(after.sourceType()).isEqualTo(RecommendationDataSource.AREA_REFERENCE);
        assertThat(jdbc.queryForObject("SELECT calculated_at FROM recommendation_snapshot WHERE id=?",
                LocalDateTime.class, after.id())).isEqualTo(LocalDateTime.parse("2026-12-31T15:00:00.123456"));
        assertThat(jdbc.queryForObject("SELECT target_month FROM recommendation_snapshot WHERE id=?",
                LocalDate.class, after.id())).isEqualTo(LocalDate.of(2027, 2, 1));
    }

    /** 테스트에서만 원두 대응 키와 공휴일 집합을 명시하고 실제 계산 모듈을 연결한다. */
    private RecommendationResponse calculateAndSave(long itemId, RecommendationRun run) {
        RecommendationInputs.Data data = inputs.load(owner(), storeId, itemId, run.today());
        RecommendationCalendar calendar = new RecommendationCalendar(Set.of(), data.seasons());
        RecommendationForecastSelector.Selection selection = selector.select(data, "BEAN_ESPRESSO",
                day -> calendar.pattern(day).orElseThrow(),
                () -> RecommendationDailyDemand.groupByMonth(data.consumption()));
        assertThat(selection).isInstanceOf(RecommendationForecastSelector.Selected.class);
        RecommendationForecast forecast = ((RecommendationForecastSelector.Selected) selection).forecast();
        return service.calculateAndSave(run, data, forecast, calendar,
                run.today(), run.today(), forecast.coverageDemand(run.expectedReceiptOn(), data.settings().coverageDays()));
    }

    @Test
    void requiresAnOuterTransactionAndRollsBackTheSavedRecommendation() {
        long itemId = createItem(storeId);
        String area = "TEST_REC52_" + storeId;
        AreaUsageReferenceFixture.insert(jdbc, area);
        jdbc.update("UPDATE store SET area_code=?, sales_band='TIER_MID', size_band='MEDIUM_STANDARD' WHERE id=?",
                area, storeId);
        jdbc.update("UPDATE item SET base_unit='G', item_kind='INGREDIENT' WHERE id=?", itemId);
        Clock clock = Clock.fixed(Instant.parse("2026-12-14T01:00:00Z"), ZoneOffset.UTC);
        RecommendationRun run = RecommendationRun.start(clock, TODAY);

        // 일시적으로 외부 트랜잭션을 중단하면 계산 전에 MANDATORY 검사가 실패해야 한다.
        TransactionTemplate suspended = new TransactionTemplate(transactions);
        suspended.setPropagationBehavior(TransactionDefinition.PROPAGATION_NOT_SUPPORTED);
        RecommendationInputs.Data data = inputs.load(owner(), storeId, itemId, TODAY);
        RecommendationCalendar calendar = new RecommendationCalendar(Set.of(), data.seasons());
        RecommendationForecast forecast = RecommendationForecast.fromAreaReference(
                areaLookup.findCandidates(data, "BEAN_ESPRESSO", null).getFirst());
        suspended.executeWithoutResult(status -> assertThrows(IllegalTransactionStateException.class,
                () -> service.calculateAndSave(run, data, forecast, calendar, TODAY, TODAY,
                        forecast.coverageDemand(TODAY, data.settings().coverageDays()))));

        // 저장 직후에는 같은 트랜잭션에서 조회되고, 롤백 후에는 DB에 남지 않아야 한다.
        RecommendationResponse response = calculateAndSave(itemId, run);
        assertThat(snapshotCount(response.id())).isOne();
        TestTransaction.flagForRollback();
        TestTransaction.end();
        assertThat(snapshotCount(response.id())).isZero();
    }

    private long snapshotCount(long id) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM recommendation_snapshot WHERE id=?", Long.class, id);
    }

    @Test
    void loadsOnlyTheMatchingBeanReferenceForANewStore() {
        String area = "TEST_REC52_" + storeId;
        AreaUsageReferenceFixture.insert(jdbc, area);
        jdbc.update("UPDATE store SET area_code=?, sales_band='TIER_MID', size_band='MEDIUM_STANDARD' WHERE id=?",
                area, storeId);
        long itemId = createItem(storeId);
        jdbc.update("UPDATE item SET name='원두', base_unit='G', item_kind='INGREDIENT' WHERE id=?", itemId);

        // 품목 대응 키는 테스트에서 명시하며 실제 점포와 품목은 인가된 조회 결과를 사용한다.
        RecommendationInputs.Data data = inputs.load(owner(), storeId, itemId, TODAY);
        List<AreaUsageReference> candidates = areaLookup.findCandidates(data, "BEAN_ESPRESSO", null);
        assertThat(candidates).hasSize(1);
        assertThat(candidates.getFirst().getAverageDailyUsage()).isEqualByComparingTo("3304.8000");
        assertThat(candidates.getFirst().getSourceKey()).isEqualTo(AreaUsageReferenceFixture.SOURCE);
        assertThat(areaLookup.findCandidates(data, "MILK_WHITE", null)).isEmpty();
    }

    @Test
    void usesTheSameDefaultsAsSettingsAndIgnoresAnotherStoresClosure() {
        long itemId = createItem(storeId);
        jdbc.update("""
                INSERT INTO store_usage_day(store_id,business_date,closed_at,created_at,updated_at)
                VALUES (?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """, otherStoreId, TODAY.minusDays(1));
        RecommendationInputs.Data data = inputs.load(owner(), storeId, itemId, TODAY);
        assertThat(data.settings()).isEqualTo(settings.get(owner(), storeId, itemId));
        assertThat(data.settings().coverageDays()).isEqualTo((short) 7);
        assertThat(data.settings().safetyStockRate()).isEqualByComparingTo("0.40");
        assertThat(data.balance().getQuantity()).isEqualTo(5);
        assertThat(data.consumption()).isEmpty();
        assertThat(data.hasStoreHistory()).isFalse();
    }

    @Test
    void rejectsStaffBeforeLoadingAnItem() {
        assertRejected(new AccountPrincipal(ownerId, AccountRole.STAFF, "test"), 1, ErrorCode.ACCESS_DENIED);
    }

    @Test
    void hidesAnotherOwnersStore() {
        assertRejected(new AccountPrincipal(ownerId + 1, AccountRole.OWNER, "test"),
                createItem(storeId), ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void rejectsExpiredOwnerEvenWhenSettingsRemainReadable() {
        expireEntitlement();
        assertRejected(owner(), createItem(storeId), ErrorCode.ENTITLEMENT_REQUIRED);
    }

    private void expireEntitlement() {
        // 실제 권한 검사가 만료 상태를 볼 수 있도록 별도 트랜잭션에서 확정한다.
        TransactionTemplate expiry = new TransactionTemplate(transactions);
        expiry.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        expiry.executeWithoutResult(status -> jdbc.update(
                "UPDATE entitlement SET expires_at=? WHERE owner_id=?",
                LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC).minusSeconds(1), ownerId));
    }

    @Test
    void rejectsEvenTheSameOwnersOtherStoreItem() {
        assertRejected(owner(), createItem(otherStoreId), ErrorCode.RESOURCE_NOT_FOUND);
    }

    private void assertRejected(AccountPrincipal principal, long itemId, ErrorCode expected) {
        BusinessException failure = assertThrows(BusinessException.class,
                () -> inputs.load(principal, storeId, itemId, TODAY));
        assertThat(failure.code()).isEqualTo(expected);
    }

    private AccountPrincipal owner() {
        return new AccountPrincipal(ownerId, AccountRole.OWNER, "test");
    }

    private long createStore(String name) {
        jdbc.update("INSERT INTO store(owner_id,name,created_at,updated_at) VALUES (?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",
                ownerId, name);
        return jdbc.queryForObject("SELECT id FROM store WHERE owner_id=? AND name=?", Long.class, ownerId, name);
    }

    private long createItem(long targetStore) {
        jdbc.update("""
                INSERT INTO item(store_id,name,base_unit,item_kind,created_at,updated_at)
                VALUES (?,'추천 품목','EA','RETAIL','2026-11-01 00:00:00','2026-11-01 00:00:00')
                """, targetStore);
        long itemId = jdbc.queryForObject("SELECT id FROM item WHERE store_id=?", Long.class, targetStore);
        jdbc.update("""
                INSERT INTO stock_balance(store_id,item_id,quantity,version,created_at,updated_at)
                VALUES (?,?,5,1,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """, targetStore, itemId);
        return itemId;
    }
}
