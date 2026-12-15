package com.stockflow.stockflow.recommendation;

import org.springframework.jdbc.core.JdbcTemplate;

/** #14에서 산출한 일평균 12건을 테스트 트랜잭션 안에서만 적재한다. */
public final class AreaUsageReferenceFixture {
    public static final String SOURCE = "SYNTHETIC_JEONPO1_RECIPE_V1";

    private AreaUsageReferenceFixture() {}

    /** 시연 DB와 충돌하지 않도록 테스트에서 지정한 지역 코드만 사용한다. */
    public static void insert(JdbcTemplate jdbc, String areaCode) {
        // 문서의 최종 참고량을 그대로 사용한다. 레시피나 로스율은 다시 계산하지 않는다.
        jdbc.update("""
                INSERT INTO area_usage_reference (
                    area_code, sales_band, size_band, item_key, base_unit,
                    period_start, period_end, average_daily_usage, source_key, is_synthetic
                )
                SELECT ?, s.sales, s.size_code, s.item_code, s.unit_code,
                       '2026-11-01', '2026-11-30', s.usage_qty, ?, TRUE
                FROM (VALUES
                    ROW('TIER_MID', 'MEDIUM_STANDARD', 'BEAN_ESPRESSO', 'G', 3304.8000),
                    ROW('TIER_MID', 'MEDIUM_STANDARD', 'MILK_WHITE', 'ML', 15120.0000),
                    ROW('TIER_MID', 'MEDIUM_STANDARD', 'SYRUP_VANILLA', 'ML', 463.5000),
                    ROW('TIER_MID', 'MEDIUM_STANDARD', 'CUP_TAKEOUT_14OZ', 'EA', 119.3000),
                    ROW('TIER_LOW', 'SMALL_TAKEOUT', 'BEAN_ESPRESSO', 'G', 1468.8000),
                    ROW('TIER_LOW', 'SMALL_TAKEOUT', 'MILK_WHITE', 'ML', 6720.0000),
                    ROW('TIER_LOW', 'SMALL_TAKEOUT', 'SYRUP_VANILLA', 'ML', 206.0000),
                    ROW('TIER_LOW', 'SMALL_TAKEOUT', 'CUP_TAKEOUT_14OZ', 'EA', 73.4000),
                    ROW('TIER_HIGH', 'LARGE_BAKERY', 'BEAN_ESPRESSO', 'G', 6426.0000),
                    ROW('TIER_HIGH', 'LARGE_BAKERY', 'MILK_WHITE', 'ML', 29400.0000),
                    ROW('TIER_HIGH', 'LARGE_BAKERY', 'SYRUP_VANILLA', 'ML', 901.3000),
                    ROW('TIER_HIGH', 'LARGE_BAKERY', 'CUP_TAKEOUT_14OZ', 'EA', 160.7000)
                ) AS s(sales, size_code, item_code, unit_code, usage_qty)
                """, areaCode, SOURCE);
    }
}
