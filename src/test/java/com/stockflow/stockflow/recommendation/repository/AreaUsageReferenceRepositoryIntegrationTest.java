package com.stockflow.stockflow.recommendation.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.recommendation.AreaUsageReferenceFixture;
import com.stockflow.stockflow.recommendation.entity.AreaUsageReference;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.transaction.annotation.Transactional;

/** 시연 DB 초기 적재 여부와 관계없이 상권 비교 조건을 MySQL에서 검증한다. */
@SpringBootTest
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
@Transactional
class AreaUsageReferenceRepositoryIntegrationTest {
    private static final String AREA = "TEST_REC52_JEONPO1";
    private static final String SALES = "TIER_MID";
    private static final String SIZE = "MEDIUM_STANDARD";
    private static final String BEAN = "BEAN_ESPRESSO";

    @Autowired private AreaUsageReferenceRepository references;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void prepareSample() {
        AreaUsageReferenceFixture.insert(jdbc, AREA);
    }

    /** 각 테스트가 끝난 뒤 추가 출처까지 함께 롤백됐는지 새 조회로 확인한다. */
    @AfterTransaction
    void leavesNoSampleRows() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM area_usage_reference WHERE area_code=?",
                Long.class, AREA)).isZero();
    }

    @Test
    void distinguishesAllThreeStoreProfilesAndFourItems() {
        assertProfile("TIER_LOW", "SMALL_TAKEOUT", "1468.8", "6720", "206", "73.4");
        assertProfile(SALES, SIZE, "3304.8", "15120", "463.5", "119.3");
        assertProfile("TIER_HIGH", "LARGE_BAKERY", "6426", "29400", "901.3", "160.7");
        // 컵과 마들렌은 모두 EA라도 같은 비교 품목으로 취급하지 않는다.
        assertThat(references.findComparableReferences(AREA, SALES, SIZE, "MADELEINE", InventoryUnit.EA, null)).isEmpty();
        assertThat(references.findComparableReferences(AREA, SALES, SIZE, "MILK_WHITE", InventoryUnit.EA, null)).isEmpty();
    }

    private void assertProfile(String sales, String size, String bean, String milk, String syrup, String cup) {
        assertUsage(sales, size, BEAN, InventoryUnit.G, bean);
        assertUsage(sales, size, "MILK_WHITE", InventoryUnit.ML, milk);
        assertUsage(sales, size, "SYRUP_VANILLA", InventoryUnit.ML, syrup);
        assertUsage(sales, size, "CUP_TAKEOUT_14OZ", InventoryUnit.EA, cup);
    }

    private void assertUsage(String sales, String size, String key, InventoryUnit unit, String expected) {
        List<AreaUsageReference> rows = references.findComparableReferences(AREA, sales, size, key, unit, null);
        assertThat(rows).as("%s / %s / %s", sales, size, key).hasSize(1);
        assertThat(rows.getFirst().getAverageDailyUsage()).isEqualByComparingTo(expected);
    }

    @Test
    void returnsOriginalDailyUsageAndSource() {
        List<AreaUsageReference> rows = references.findComparableReferences(
                AREA, SALES, SIZE, BEAN, InventoryUnit.G, null);
        assertThat(rows).hasSize(1);
        AreaUsageReference row = rows.getFirst();
        assertThat(row.getAverageDailyUsage()).isEqualByComparingTo("3304.8000");
        assertThat(row.getIsSynthetic()).isTrue();
        assertThat(row.getSourceKey()).isEqualTo("SYNTHETIC_JEONPO1_RECIPE_V1");
    }

    @Test
    void requiresEveryComparisonField() {
        // 매번 한 조건만 바꿔 특정 필터가 빠져도 테스트가 실패하도록 한다.
        assertThat(references.findComparableReferences("TEST_OTHER", SALES, SIZE, BEAN, InventoryUnit.G, null)).isEmpty();
        assertThat(references.findComparableReferences(AREA, "TIER_LOW", SIZE, BEAN, InventoryUnit.G, null)).isEmpty();
        assertThat(references.findComparableReferences(AREA, SALES, "SMALL_TAKEOUT", BEAN, InventoryUnit.G, null)).isEmpty();
        assertThat(references.findComparableReferences(AREA, SALES, SIZE, "MATCHA_POWDER", InventoryUnit.G, null)).isEmpty();
        assertThat(references.findComparableReferences(AREA, SALES, SIZE, BEAN, InventoryUnit.EA, null)).isEmpty();
    }

    @Test
    void retainsAllSourcesWithoutPickingOneArbitrarily() {
        insert("TEST_SECOND_SOURCE");
        assertThat(references.findComparableReferences(AREA, SALES, SIZE, BEAN, InventoryUnit.G, null))
                .extracting(AreaUsageReference::getSourceKey)
                .containsExactlyInAnyOrder("SYNTHETIC_JEONPO1_RECIPE_V1", "TEST_SECOND_SOURCE");
    }

    /** 같은 비교 조건을 가진 두 행 중 요청한 ID만 조회하고, 다른 조건의 행은 대체하지 않는다. */
    @Test
    void filtersByIdWithoutBypassingStoreOrItemConditions() {
        insert("TEST_SECOND_SOURCE");
        long id = jdbc.queryForObject("""
                SELECT id FROM area_usage_reference WHERE area_code=? AND source_key='TEST_SECOND_SOURCE'
                """, Long.class, AREA);
        assertThat(references.findComparableReferences(AREA, SALES, SIZE, BEAN, InventoryUnit.G, id))
                .extracting(AreaUsageReference::getSourceKey).containsExactly("TEST_SECOND_SOURCE");
        assertThat(references.findComparableReferences("TEST_OTHER", SALES, SIZE, BEAN, InventoryUnit.G, id)).isEmpty();
        assertThat(references.findComparableReferences(AREA, SALES, SIZE, "MILK_WHITE", InventoryUnit.ML, id)).isEmpty();
        assertThat(references.findComparableReferences(AREA, SALES, SIZE, BEAN, InventoryUnit.G, -1L)).isEmpty();
    }

    private void insert(String source) {
        jdbc.update("""
                INSERT INTO area_usage_reference(area_code, sales_band, size_band, item_key, base_unit,
                    period_start, period_end, average_daily_usage, source_key, is_synthetic)
                VALUES (?, ?, ?, ?, 'G', '2026-11-01', '2026-11-30', 3304.8000, ?, TRUE)
                """, AREA, SALES, SIZE, BEAN, source);
    }
}
