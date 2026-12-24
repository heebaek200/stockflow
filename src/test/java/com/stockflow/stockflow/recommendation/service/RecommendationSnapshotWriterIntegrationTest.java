package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.account.OwnerFixture;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.inventory.enums.BusinessDayType;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.inventory.enums.ItemKind;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.inventory.repository.StockBalanceRepository;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse.Calculation;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse.DayTypeDemand;
import com.stockflow.stockflow.recommendation.entity.ItemReorderSetting;
import com.stockflow.stockflow.recommendation.entity.RecommendationSnapshot;
import com.stockflow.stockflow.recommendation.enums.ForecastBasis;
import com.stockflow.stockflow.recommendation.enums.RecommendationDataSource;
import com.stockflow.stockflow.recommendation.enums.RecommendationSource;
import com.stockflow.stockflow.recommendation.enums.RecommendationWarning;
import com.stockflow.stockflow.recommendation.enums.SafetyStockBasis;
import com.stockflow.stockflow.recommendation.repository.ItemReorderSettingRepository;
import com.stockflow.stockflow.recommendation.repository.RecommendationSnapshotRepository;
import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService.Settings;
import com.stockflow.stockflow.recommendation.service.RecommendationSnapshotWriter.Result;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.repository.StoreRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** MySQL JSON에 추천 수량과 산정 당시 설정이 보존되는지 검증한다. */
@SpringBootTest
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
@Transactional
class RecommendationSnapshotWriterIntegrationTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private StoreRepository stores;
    @Autowired private ItemRepository items;
    @Autowired private StockBalanceRepository balances;
    @Autowired private ItemReorderSettingRepository settings;
    @Autowired private RecommendationSnapshotWriter writer;
    @Autowired private RecommendationSnapshotRepository snapshots;
    @Autowired private EntityManager entityManager;

    @Test
    void preservesShortageWarningAndZeroAvailabilityWithoutChangingActualStock() {
        Item item = createItem();
        jdbc.update("""
                INSERT INTO stock_balance(store_id, item_id, quantity, version, created_at, updated_at)
                VALUES (?, ?, 1, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, item.getStore().getId(), item.getId());
        StockBalance balance = balances.findByStore_IdAndItem_Id(item.getStore().getId(), item.getId()).orElseThrow();
        Settings applied = new Settings((short) 28, (short) 2, null, null, ForecastBasis.DAILY_AVERAGE,
                SafetyStockBasis.DAILY_CONSUMPTION_PERCENT, new BigDecimal("0.40"), 1, 1);
        LocalDate today = LocalDate.of(2026, 12, 14);
        LocalDate arrival = today.plusDays(1);
        TreeMap<LocalDate, BigDecimal> observations = new TreeMap<>();
        for (int day = 1; day <= 7; day++) {
            observations.put(today.minusDays(day), BigDecimal.valueOf(5));
        }
        RecommendationInputs.Data data = new RecommendationInputs.Data(
                item, balance, applied, 10, observations, List.of());
        RecommendationCalendar calendar = new RecommendationCalendar(Set.of(), List.of());
        RecommendationForecast forecast = RecommendationForecast.fromDailyHistory(
                observations, date -> calendar.pattern(date).orElseThrow());

        // 별도로 지정한 입고 전 예상 소비량 2와 현재고 1의 차이를 계산 단계부터 저장까지 추적한다.
        Value before = Value.of(2);
        Value projected = Value.of(balance.getQuantity()).add(before.negate());
        RecommendationOrderPlan.Result plan = RecommendationOrderPlan.calculate(
                forecast, applied, balance.getQuantity(),
                new RecommendationOrderPlan.Consumption(forecast.coverageDemand(arrival, applied.coverageDays()),
                        null, before, projected, null));
        Result result = RecommendationResultFactory.create(data, forecast, plan, calendar, today);
        RecommendationResponse response = writer.save(item, OffsetDateTime.parse("2026-12-14T10:00:00+09:00"),
                arrival, YearMonth.from(today).plusMonths(1), result);
        entityManager.flush();
        entityManager.clear();

        assertThat(response.recommendedQuantity()).isEqualTo(12);
        assertThat(response.calculation().expectedAvailableStock()).isZero();
        assertThat(response.warnings()).containsExactly(RecommendationWarning.PRE_RECEIPT_SHORTAGE);
        RecommendationSnapshot saved = snapshots.findById(response.id()).orElseThrow();
        assertThat(saved.getRecommendedQuantity()).isEqualTo(12);
        assertThat(saved.getCalculationInput().path("expectedAvailableStock").isNumber()).isTrue();
        assertThat(saved.getCalculationInput().path("expectedAvailableStock").decimalValue()).isZero();
        assertThat(saved.getCalculationInput().path("currentStock").asLong()).isEqualTo(1);
        assertThat(saved.getResultDetails().path("warnings").path(0).asString()).isEqualTo("PRE_RECEIPT_SHORTAGE");
        StockBalance unchanged = balances.findById(balance.getId()).orElseThrow();
        assertThat(unchanged.getQuantity()).isEqualTo(1);
        assertThat(unchanged.getVersion()).isEqualTo(1);
    }

    @Test
    void storesZeroAndKeepsCalculationAndWarningsAfterSettingsChange() {
        Item item = createItem();
        ItemReorderSetting setting = ItemReorderSetting.forItem(item);
        changeCoverage(setting, (short) 3);
        settings.saveAndFlush(setting);
        Settings applied = new Settings((short) 28, (short) 3, null, null, ForecastBasis.DAILY_AVERAGE,
                SafetyStockBasis.DAILY_CONSUMPTION_PERCENT, new BigDecimal("0.40"), 1, 1);
        Calculation calculation = new Calculation(60, new BigDecimal("41.4"), BigDecimal.valueOf(60),
                BigDecimal.valueOf(4), 3, 9, applied, "TEST_AREA_SOURCE");
        Result result = new Result(0, RecommendationSource.AREA_REFERENCE, calculation,
                List.of(new DayTypeDemand(BusinessDayType.WEEKDAY, new BigDecimal("41.4"))),
                List.of(RecommendationWarning.AREA_ESTIMATE), "상권 참고로 산정했습니다.");
        LocalDate expectedReceipt = LocalDate.of(2027, 1, 12);

        RecommendationResponse response = writer.save(item, OffsetDateTime.parse("2026-12-14T16:12:30.123456789+09:00"),
                expectedReceipt, YearMonth.of(2027, 1), result);
        changeCoverage(setting, (short) 7);
        entityManager.flush();
        entityManager.clear();

        RecommendationSnapshot saved = snapshots.findById(response.id()).orElseThrow();
        assertThat(response.recommendedQuantity()).isZero();
        assertThat(response.sourceType()).isEqualTo(RecommendationDataSource.AREA_REFERENCE);
        assertThat(response.aiExplanation()).isNull();
        assertThat(saved.getRecommendedQuantity()).isZero();
        assertThat(saved.getCalculatedAt()).isEqualTo(LocalDateTime.parse("2026-12-14T07:12:30.123456"));
        assertThat(saved.getExpectedReceiptOn()).isEqualTo(expectedReceipt);
        assertThat(saved.getTargetMonth()).isEqualTo(LocalDate.of(2027, 1, 1));
        assertThat(saved.getSourceType()).isEqualTo(RecommendationSource.AREA_REFERENCE);
        assertThat(saved.getCalculationInput().path("unit").asString()).isEqualTo("G");
        assertThat(saved.getCalculationInput().path("expectedCoverageConsumption").decimalValue())
                .isEqualByComparingTo("41.4");
        assertThat(saved.getCalculationInput().path("settings").path("coverageDays").asInt()).isEqualTo(3);
        assertThat(saved.getCalculationInput().path("sourceKey").asString()).isEqualTo("TEST_AREA_SOURCE");
        assertThat(saved.getResultDetails().path("warnings").path(0).asString()).isEqualTo("AREA_ESTIMATE");
        assertThat(saved.getResultDetails().path("dayTypeDemands").path(0).path("estimatedQuantity").decimalValue())
                .isEqualByComparingTo("41.4");
        assertThat(saved.getResultDetails().path("explanation").asString()).isEqualTo(result.explanation());
        assertThat(settings.findByItem_Id(item.getId()).orElseThrow().getCoverageDays()).isEqualTo((short) 7);
    }

    private Item createItem() {
        String token = UUID.randomUUID().toString();
        String email = token + "@example.test";
        jdbc.update("""
            INSERT INTO owner(id, email, signup_method, password_hash, display_name, created_at, updated_at)
            VALUES (?, ?, 'EMAIL', 'test-hash', '추천 스냅샷 점주', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
            """, OwnerFixture.nextId(jdbc), email);
        long ownerId = jdbc.queryForObject("SELECT id FROM owner WHERE email = ?", Long.class, email);
        jdbc.update("""
            INSERT INTO store(owner_id, name, created_at, updated_at)
            VALUES (?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
            """, ownerId, token);
        long storeId = jdbc.queryForObject("SELECT id FROM store WHERE name = ?", Long.class, token);
        Store store = stores.findById(storeId).orElseThrow();
        return items.saveAndFlush(Item.create(store, "스냅샷 원두", InventoryUnit.G, ItemKind.INGREDIENT,
                null, null, null));
    }

    private static void changeCoverage(ItemReorderSetting setting, short coverageDays) {
        setting.update((short) 28, coverageDays, null, null, ForecastBasis.DAILY_AVERAGE,
                SafetyStockBasis.DAILY_CONSUMPTION_PERCENT, new BigDecimal("0.40"), 1, 1);
    }
}
