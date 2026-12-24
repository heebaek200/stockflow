package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.account.OwnerFixture;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.inventory.enums.ItemKind;
import com.stockflow.stockflow.inventory.enums.MovementType;
import com.stockflow.stockflow.inventory.repository.StockBalanceRepository;
import com.stockflow.stockflow.inventory.repository.StockReceiptLineRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.NavigableMap;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** MySQL에서 유효 소비와 마감을 추천 관측 일자로 집계하는지 검증한다. */
@SpringBootTest
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
@Transactional
class RecommendationObservationsIntegrationTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private RecommendationObservations observations;
    @Autowired private StockBalanceRepository balances;
    @Autowired private StockReceiptLineRepository receiptLines;

    @Test
    void appliesSaleRevisionsToOriginalDatesAndIncludesOnlyConfirmedZeroDays() {
        Fixture retail = createFixture(ItemKind.RETAIL);
        long corrected = movement(retail, 1, 100, -10, 2, MovementType.SALE, null);
        long cancelled = movement(retail, 2, 90, -6, 4, MovementType.SALE, null);
        movement(retail, 3, 84, 3, 10, MovementType.CORRECTION, corrected);
        movement(retail, 4, 87, 6, 10, MovementType.CANCELLATION, cancelled);
        movement(retail, 5, 93, -4, 10, MovementType.SALE, null);
        movement(retail, 6, 89, -3, 6, MovementType.CONSUMPTION_ISSUE, null);
        movement(retail, 7, 86, -2, 7, MovementType.OTHER_ISSUE, null);
        finish(retail, 7, 84);
        closure(retail, 1, true);
        closure(retail, 2, true);
        closure(retail, 3, true);
        closure(retail, 5, false);
        closure(retail, 10, true);

        NavigableMap<LocalDate, BigDecimal> sample = observations.load(balance(retail), date(10), 28);

        assertThat(sample.keySet()).containsExactly(date(2), date(3));
        assertThat(sample.get(date(2))).isEqualByComparingTo("7");
        assertThat(sample.get(date(3))).isEqualByComparingTo("0");
    }

    @Test
    void countsOnlyDirectConsumptionForIngredientsAndUsesLookbackBoundary() {
        Fixture ingredient = createFixture(ItemKind.INGREDIENT);
        Fixture otherStore = createFixture(ItemKind.INGREDIENT);
        movement(ingredient, 1, 100, -9, 5, MovementType.CONSUMPTION_ISSUE, null);
        movement(ingredient, 2, 91, -4, 6, MovementType.CONSUMPTION_ISSUE, null);
        movement(ingredient, 3, 87, -2, 6, MovementType.OTHER_ISSUE, null);
        movement(ingredient, 4, 85, -3, 8, MovementType.SALE, null);
        movement(otherStore, 1, 100, -8, 6, MovementType.CONSUMPTION_ISSUE, null);
        closure(otherStore, 7, true);
        finish(ingredient, 4, 82);

        NavigableMap<LocalDate, BigDecimal> sample = observations.load(balance(ingredient), date(10), 4);

        assertThat(sample.keySet()).containsExactly(date(6));
        assertThat(sample.get(date(6))).isEqualByComparingTo("4");
    }

    @Test
    void countsOriginalReceiptsPerStoreAndItemAtTheNineAndTenBoundary() {
        Fixture primary = createFixture(ItemKind.INGREDIENT);
        Fixture anotherStore = createFixture(ItemKind.INGREDIENT);
        jdbc.update("""
            INSERT INTO item(store_id, name, base_unit, item_kind, created_at, updated_at)
            VALUES (?, '같은 점포의 별도 품목', 'EA', 'INGREDIENT', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
            """, primary.storeId());
        long anotherItem = jdbc.queryForObject("""
            SELECT id FROM item WHERE store_id = ? AND name = '같은 점포의 별도 품목'
            """, Long.class, primary.storeId());

        for (int day = 1; day <= 9; day++) {
            addReceiptLine(receipt(primary, day), primary.itemId());
        }
        addReceiptLine(receipt(primary, 11), anotherItem);
        addReceiptLine(receipt(anotherStore, 1), anotherStore.itemId());
        assertThat(receiptLines.countOriginalReceipts(primary.storeId(), primary.itemId())).isEqualTo(9);

        long sharedReceipt = receipt(primary, 10);
        addReceiptLine(sharedReceipt, primary.itemId());
        addReceiptLine(sharedReceipt, anotherItem);
        assertThat(receiptLines.countOriginalReceipts(primary.storeId(), primary.itemId())).isEqualTo(10);
        assertThat(receiptLines.countOriginalReceipts(primary.storeId(), anotherItem)).isEqualTo(2);
        assertThat(receiptLines.countOriginalReceipts(anotherStore.storeId(), primary.itemId())).isZero();
    }

    private Fixture createFixture(ItemKind kind) {
        String token = UUID.randomUUID().toString();
        String email = token + "@example.test";
        jdbc.update("""
            INSERT INTO owner(id, email, signup_method, password_hash, display_name, created_at, updated_at)
            VALUES (?, ?, 'EMAIL', 'test-hash', '추천 테스트 점주', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
            """, OwnerFixture.nextId(jdbc), email);
        long ownerId = jdbc.queryForObject("SELECT id FROM owner WHERE email = ?", Long.class, email);
        jdbc.update("""
            INSERT INTO store(owner_id, name, created_at, updated_at)
            VALUES (?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
            """, ownerId, token);
        long storeId = jdbc.queryForObject("SELECT id FROM store WHERE name = ?", Long.class, token);
        // UTC 11월 1일 15시는 한국 업무일 11월 2일의 시작이다.
        jdbc.update("""
            INSERT INTO item(store_id, name, base_unit, item_kind, created_at, updated_at)
            VALUES (?, '추천 테스트 품목', 'EA', ?, '2026-11-01 15:00:00', '2026-11-01 15:00:00')
            """, storeId, kind.name());
        long itemId = jdbc.queryForObject("SELECT id FROM item WHERE store_id = ?", Long.class, storeId);
        jdbc.update("""
            INSERT INTO stock_balance(store_id, item_id, quantity, version, created_at, updated_at)
            VALUES (?, ?, 100, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
            """, storeId, itemId);
        long balanceId = jdbc.queryForObject("SELECT id FROM stock_balance WHERE item_id = ?", Long.class, itemId);
        return new Fixture(ownerId, storeId, itemId, balanceId);
    }

    private long movement(Fixture fixture, long version, long before, long delta, int day,
                          MovementType type, Long originalId) {
        jdbc.update("""
            INSERT INTO stock_movement(stock_balance_id, balance_version, movement_type,
                quantity_before, quantity_delta, quantity_after, business_date, occurred_at,
                actor_type, actor_owner_id, revises_movement_id, reason)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'OWNER', ?, ?, ?)
            """, fixture.balanceId(), version, type.name(), before, delta, before + delta, date(day),
                date(day).atStartOfDay(), fixture.ownerId(), originalId, originalId == null ? null : "테스트 정정");
        return jdbc.queryForObject("""
            SELECT id FROM stock_movement WHERE stock_balance_id = ? AND balance_version = ?
            """, Long.class, fixture.balanceId(), version);
    }

    private void closure(Fixture fixture, int day, boolean closed) {
        jdbc.update("""
            INSERT INTO store_usage_day(store_id, business_date, closed_at, created_at, updated_at)
            VALUES (?, ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
            """, fixture.storeId(), date(day), closed ? date(day).atStartOfDay() : null);
    }

    private void finish(Fixture fixture, long version, long quantity) {
        jdbc.update("UPDATE stock_balance SET version = ?, quantity = ? WHERE id = ?",
                version, quantity, fixture.balanceId());
    }

    private long receipt(Fixture fixture, int day) {
        jdbc.update("""
            INSERT INTO stock_receipt(store_id, received_at, actor_type, actor_owner_id)
            VALUES (?, ?, 'OWNER', ?)
            """, fixture.storeId(), date(day).atStartOfDay(), fixture.ownerId());
        return jdbc.queryForObject("""
            SELECT id FROM stock_receipt WHERE store_id = ? AND received_at = ?
            """, Long.class, fixture.storeId(), date(day).atStartOfDay());
    }

    private void addReceiptLine(long receiptId, long itemId) {
        jdbc.update("INSERT INTO stock_receipt_line(stock_receipt_id, item_id, quantity) VALUES (?, ?, 1)",
                receiptId, itemId);
    }

    private StockBalance balance(Fixture fixture) {
        return balances.findByStore_IdAndItem_Id(fixture.storeId(), fixture.itemId()).orElseThrow();
    }

    private static LocalDate date(int day) {
        return LocalDate.of(2026, 11, day);
    }

    private record Fixture(long ownerId, long storeId, long itemId, long balanceId) {}
}
