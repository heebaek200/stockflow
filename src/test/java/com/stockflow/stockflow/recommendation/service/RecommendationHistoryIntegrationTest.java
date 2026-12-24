package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.account.OwnerFixture;


import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.recommendation.dto.RecommendationRequest;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.JsonNode;

/** 추천 스냅샷 조회와 월별 실제 발주량의 HTTP 계약을 검증한다. */
class RecommendationHistoryIntegrationTest extends RecommendationIntegrationSupport {

    /** 연도가 바뀌어도 양끝을 포함한 월 개수로 제한하며, 대시보드와 별개로 적용한다. */
    @ParameterizedTest
    @CsvSource({
            "2025-12,2026-11,12",
            "2025-12,2026-12,13",
            "2025-01,2026-12,24"
    })
    void acceptsOrderTrendIncludingBothEnds(String fromMonth, String toMonth, int months) throws Exception {
        long itemId = createItem(storeId);
        AccountPrincipal principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        try {
            mvc.perform(get("/api/stores/{storeId}/items/{itemId}/order-trend", storeId, itemId)
                            .header("Authorization", "Bearer " + tokens.issue(principal).accessToken())
                            .param("fromMonth", fromMonth).param("toMonth", toMonth))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.actualOrders.length()").value(months))
                    .andExpect(jsonPath("$.data.actualOrders[0].month").value(fromMonth))
                    .andExpect(jsonPath("$.data.actualOrders[%d].month", months - 1).value(toMonth));
        } finally {
            sessions.revoke(principal);
        }
    }

    /** 24개월의 첫날과 마지막 날을 포함하고 범위 밖의 발주는 단위 검증과 집계에서 제외한다. */
    @Test
    void aggregatesOnlyOrdersWithinInclusiveTwentyFourMonthRange() throws Exception {
        long itemId = createItem(storeId);
        jdbc.update("""
                INSERT INTO supplier(owner_id, name, created_at, updated_at)
                VALUES (?, '발주 기간 검증 거래처', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, ownerId);

        // 범위 밖의 발주가 조회되면 응답에서 해당 월이 생략되더라도 단위 혼합 오류가 발생한다.
        record Order(String date, int quantity, String unit) {}
        for (Order order : List.of(
                new Order("2024-11-30", 100, "G"),
                new Order("2024-12-01", 10, "EA"),
                new Order("2025-12-01", 20, "EA"),
                new Order("2026-11-30", 30, "EA"),
                new Order("2026-12-01", 200, "G"))) {
            jdbc.update("""
                    INSERT INTO purchase_order(store_id, supplier_id, ordered_on, created_at, updated_at)
                    SELECT ?, id, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6) FROM supplier WHERE owner_id = ?
                    """, storeId, order.date(), ownerId);
            assertThat(jdbc.update("""
                    INSERT INTO purchase_order_line(purchase_order_id, item_id, quantity, base_unit)
                    SELECT id, ?, ?, ? FROM purchase_order WHERE store_id = ? AND ordered_on = ?
                    """, itemId, order.quantity(), order.unit(), storeId, order.date())).isOne();
        }

        AccountPrincipal principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        try {
            ResultActions result = mvc.perform(get("/api/stores/{storeId}/items/{itemId}/order-trend", storeId, itemId)
                            .header("Authorization", "Bearer " + tokens.issue(principal).accessToken())
                            .param("fromMonth", "2024-12").param("toMonth", "2026-11"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.unit").value("EA"))
                    .andExpect(jsonPath("$.data.actualOrders.length()").value(24));

            Map<String, Integer> quantities = Map.of("2024-12", 10, "2025-12", 20, "2026-11", 30);
            YearMonth start = YearMonth.of(2024, 12);
            for (int i = 0; i < 24; i++) {
                String month = start.plusMonths(i).toString();
                result.andExpect(jsonPath("$.data.actualOrders[%d].month", i).value(month))
                        .andExpect(jsonPath("$.data.actualOrders[%d].quantity", i).value(quantities.getOrDefault(month, 0)));
            }
        } finally {
            sessions.revoke(principal);
        }
    }

    /** UTC 조회 경계가 DB 범위 안에 있는 최초 시작일과 마지막 종료일은 허용한다. */
    @Test
    void acceptsSupportedUtcBoundsIncludingLastKoreanDay() throws Exception {
        long itemId = prepareFivePerDay(3);
        long id = execution.recommend(owner(), storeId, new RecommendationRequest(itemId, TODAY.plusDays(1))).id();
        entityManager.flush();
        entityManager.clear();

        AccountPrincipal principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        try {
            // 종료일 다음 날의 한국 자정은 UTC로 변환하면 아직 9999년 12월 31일이다.
            mvc.perform(get("/api/stores/{storeId}/recommendations", storeId)
                            .header("Authorization", "Bearer " + tokens.issue(principal).accessToken())
                            .param("fromDate", "1000-01-02").param("toDate", "9999-12-31"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.items[0].id").value(id));
        } finally {
            sessions.revoke(principal);
        }
    }

    /** 25개월과 DB 범위 밖의 연도, 한국 자정을 UTC로 바꿨을 때 전년으로 넘어가는 하한을 검사한다. */
    @ParameterizedTest
    @CsvSource({
            "fromMonth=2024-12&toMonth=2026-12,toMonth",
            "fromMonth=0999-12&toMonth=1000-01,fromMonth",
            "fromDate=0000-01-01,fromDate",
            "fromDate=1000-01-01,fromDate",
            "toDate=0999-12-31,toDate"
    })
    void rejectsUnsupportedQueryRange(String query, String field) throws Exception {
        long itemId = createItem(storeId);
        String path = field.endsWith("Month") ? "/items/" + itemId + "/order-trend" : "/recommendations";
        AccountPrincipal principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        try {
            mvc.perform(get("/api/stores/{storeId}" + path + "?" + query, storeId)
                            .header("Authorization", "Bearer " + tokens.issue(principal).accessToken()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value(field))
                    .andExpect(jsonPath("$.errors[0].code").value("OUT_OF_RANGE"));
        } finally {
            sessions.revoke(principal);
        }
    }

    /** 손상된 한 건을 숨기거나 누락 수량을 0으로 복원하지 않고, 원문은 로그에 남기지 않는다. */
    @ParameterizedTest
    @ValueSource(strings = {"unit", "currentStock", "settings", "settings.coverageDays", "warnings",
            "explanation", "dayTypeDemands[0].estimatedQuantity", "invalidUnit", "blankExplanation"})
    @ExtendWith(OutputCaptureExtension.class)
    void rejectsBrokenSnapshotWithoutLoggingContents(String field, CapturedOutput output) throws Exception {
        long itemId = prepareFivePerDay(3);
        long id = execution.recommend(owner(), storeId, new RecommendationRequest(itemId, TODAY.plusDays(1))).id();
        entityManager.flush();
        String marker = "REDACTED_TEST_MARKER_" + UUID.randomUUID();
        // 잘못된 Enum 원문이 Jackson 예외 메시지를 통해 로그에 노출되는 경우도 검출한다.
        int changed = switch (field) {
            case "invalidUnit" -> jdbc.update("""
                    UPDATE recommendation_snapshot SET calculation_input=JSON_SET(calculation_input,'$.unit',?)
                    WHERE id=?
                    """, marker, id);
            case "blankExplanation" -> jdbc.update("""
                    UPDATE recommendation_snapshot SET result_details=JSON_SET(result_details,'$.explanation','  '),
                        ai_explanation=? WHERE id=?
                    """, marker, id);
            case "warnings", "explanation", "dayTypeDemands[0].estimatedQuantity" -> jdbc.update("""
                    UPDATE recommendation_snapshot SET result_details=JSON_REMOVE(result_details,?),
                        ai_explanation=? WHERE id=?
                    """, "$." + field, marker, id);
            default -> jdbc.update("""
                    UPDATE recommendation_snapshot SET calculation_input=JSON_REMOVE(calculation_input,?),
                        ai_explanation=? WHERE id=?
                    """, "$." + field, marker, id);
        };
        assertThat(changed).isOne();
        entityManager.clear();
        AccountPrincipal principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        try {
            String bearer = "Bearer " + tokens.issue(principal).accessToken();
            for (String suffix : List.of("", "/" + id)) {
                int start = output.getAll().length();
                mvc.perform(get("/api/stores/{storeId}/recommendations" + suffix, storeId)
                                .header("Authorization", bearer))
                        .andExpect(status().isInternalServerError())
                        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
                assertThat(output.getAll().substring(start)).contains("snapshotId=" + id, "type=")
                        .doesNotContain(marker);
            }
        } finally {
            sessions.revoke(principal);
        }
    }

    /** 발주 등록·수정·삭제는 실제 발주 추세만 변경하고 현재고와 버전은 유지한다. */
    @Test
    void tracksActiveOrdersWithoutChangingStock() throws Exception {
        long itemId = createItem(storeId);
        String balance = "SELECT quantity,version FROM stock_balance WHERE item_id=?";
        Map<String, Object> before = jdbc.queryForMap(balance, itemId);
        jdbc.update("""
                INSERT INTO supplier(owner_id,name,created_at,updated_at)
                VALUES (?,'월별 발주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """, ownerId);
        long supplier = jdbc.queryForObject("SELECT id FROM supplier WHERE owner_id=?", Long.class, ownerId);
        String body = """
                {"supplierId":%d,"orderedOn":"2026-12-01","items":[{"itemId":%d,"quantity":%d}]}
                """;
        String orders = "/api/stores/{storeId}/orders";
        AccountPrincipal principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        try {
            String bearer = "Bearer " + tokens.issue(principal).accessToken();
            // 같은 달의 두 건을 합산하고 이전 달은 발주가 없으므로 0이다.
            assertTrend(bearer, itemId, 0);
            long orderId = 0;
            for (int quantity : List.of(3, 7)) {
                byte[] response = mvc.perform(post(orders, storeId).header("Authorization", bearer)
                                .contentType(MediaType.APPLICATION_JSON).content(body.formatted(supplier, itemId, quantity)))
                        .andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray();
                orderId = mapper.readTree(response).get("data").get("id").longValue();
            }
            assertTrend(bearer, itemId, 10);
            mvc.perform(put(orders + "/{id}", storeId, orderId).header("Authorization", bearer)
                            .contentType(MediaType.APPLICATION_JSON).content(body.formatted(supplier, itemId, 2)))
                    .andExpect(status().isOk());
            assertTrend(bearer, itemId, 5);
            mvc.perform(delete(orders + "/{id}", storeId, orderId).header("Authorization", bearer))
                    .andExpect(status().isNoContent());
            assertTrend(bearer, itemId, 3);
            assertThat(jdbc.queryForMap(balance, itemId)).isEqualTo(before);
        } finally {
            sessions.revoke(principal);
        }
    }

    /** 월 오름차순과 빈 월의 0, 실제 발주 합계를 함께 확인한다. */
    private void assertTrend(String bearer, long itemId, long december) throws Exception {
        entityManager.flush();
        entityManager.clear();
        mvc.perform(get("/api/stores/{storeId}/items/{itemId}/order-trend", storeId, itemId)
                        .header("Authorization", bearer).param("fromMonth", "2026-11").param("toMonth", "2026-12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.itemId").value(itemId))
                .andExpect(jsonPath("$.data.unit").value("EA"))
                .andExpect(jsonPath("$.data.actualOrders.length()").value(2))
                .andExpect(jsonPath("$.data.actualOrders[0].month").value("2026-11"))
                .andExpect(jsonPath("$.data.actualOrders[0].quantity").value(0))
                .andExpect(jsonPath("$.data.actualOrders[1].month").value("2026-12"))
                .andExpect(jsonPath("$.data.actualOrders[1].quantity").value(december));
    }

    /** 같은 달의 발주 두 건으로 단위 오류와 64비트 월 합계 경계를 각각 검증한다. */
    @ParameterizedTest
    @ValueSource(strings = {"mixed", "missing", "maximum", "overflow"})
    void checksMonthlyOrderUnitsAndQuantityRange(String scenario) throws Exception {
        long itemId = createItem(storeId);
        jdbc.update("""
                INSERT INTO supplier(owner_id,name,created_at,updated_at)
                VALUES (?,'추세 검증 거래처',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """, ownerId);
        for (int day = 1; day <= 2; day++) {
            jdbc.update("""
                    INSERT INTO purchase_order(store_id,supplier_id,ordered_on,created_at,updated_at)
                    SELECT ?,id,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6) FROM supplier WHERE owner_id=?
                    """, storeId, TODAY.withDayOfMonth(day), ownerId);
        }
        // 단위 오류 사례는 작은 수량으로 고정해 합계 초과와 분리한다.
        String secondUnit = switch (scenario) {
            case "mixed" -> "G";
            case "missing" -> null;
            default -> "EA";
        };
        long firstQuantity = switch (scenario) {
            case "maximum" -> Long.MAX_VALUE - 1;
            case "overflow" -> Long.MAX_VALUE;
            default -> 1L;
        };
        assertThat(jdbc.update("""
                INSERT INTO purchase_order_line(purchase_order_id,item_id,quantity,base_unit)
                SELECT id,?,IF(DAY(ordered_on)=1,?,1),IF(DAY(ordered_on)=1,'EA',?)
                FROM purchase_order WHERE store_id=?
                """, itemId, firstQuantity, secondUnit, storeId)).isEqualTo(2);

        AccountPrincipal principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        try {
            ResultActions result = mvc.perform(get("/api/stores/{storeId}/items/{itemId}/order-trend",
                            storeId, itemId)
                    .param("fromMonth", "2026-12").param("toMonth", "2026-12")
                    .header("Authorization", "Bearer " + tokens.issue(principal).accessToken()));
            if ("maximum".equals(scenario)) {
                result.andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.actualOrders[0].quantity").value(Long.MAX_VALUE));
                return;
            }
            boolean overflow = "overflow".equals(scenario);
            result.andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value(overflow ? "toMonth" : "itemId"))
                    .andExpect(jsonPath("$.errors[0].code").value(overflow ? "OUT_OF_RANGE" : "INVALID_VALUE"));
        } finally {
            sessions.revoke(principal);
        }
    }

    /** 이용권이 만료돼도 삭제 품목의 이력은 조회할 수 있고 다른 점포의 품목은 거절한다. */
    @Test
    void readsDeletedItemHistoryAfterExpiryWithinStoreOnly() throws Exception {
        long itemId = prepareFivePerDay(3);
        long otherItem = createItem(otherStoreId);
        RecommendationResponse saved = execution.recommend(owner(), storeId,
                new RecommendationRequest(itemId, TODAY.plusDays(1)));
        entityManager.flush();
        jdbc.update("UPDATE item SET deleted_at=UTC_TIMESTAMP(6) WHERE id=?", itemId);
        entityManager.clear();
        expireEntitlement();
        AccountPrincipal principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        try {
            String bearer = "Bearer " + tokens.issue(principal).accessToken();
            String path = "/api/stores/{storeId}/recommendations";
            mvc.perform(get(path, storeId).param("itemId", Long.toString(itemId)).header("Authorization", bearer))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].id").value(saved.id()));
            mvc.perform(get(path + "/{id}", storeId, saved.id()).header("Authorization", bearer))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(saved.id()));
            assertTrend(bearer, itemId, 0);
            mvc.perform(get(path, storeId).param("itemId", Long.toString(otherItem)).header("Authorization", bearer))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
            mvc.perform(get("/api/stores/{storeId}/items/{itemId}/order-trend", storeId, otherItem)
                            .header("Authorization", bearer))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        } finally {
            sessions.revoke(principal);
        }
    }

    /** 존재하지 않는 날짜, 역전 기간, 미래 월과 페이지 범위 오류를 구분한다. */
    @Test
    void validatesHistoryAndOrderTrendFilters() throws Exception {
        long itemId = createItem(storeId);
        AccountPrincipal principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        try {
            String bearer = "Bearer " + tokens.issue(principal).accessToken();
            String history = "/api/stores/{storeId}/recommendations";
            String trend = "/api/stores/{storeId}/items/" + itemId + "/order-trend";
            mvc.perform(get(history, storeId).header("Authorization", bearer).param("fromDate", "2026-02-29"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
            for (String path : List.of(history + "/items?size=101", history + "?fromDate=2026-12-02&toDate=2026-12-01",
                    history + "?page=21474837", history + "?size=101", trend + "?fromMonth=2026-11",
                    trend + "?fromMonth=2026-12&toMonth=2026-11", trend + "?fromMonth=2026-12&toMonth=2027-01")) {
                mvc.perform(get(path, storeId).header("Authorization", bearer))
                        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
            }
            mvc.perform(get(trend, storeId).header("Authorization", bearer))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.actualOrders.length()").value(6))
                    .andExpect(jsonPath("$.data.actualOrders[0].month").value("2026-07"))
                    .andExpect(jsonPath("$.data.actualOrders[5].month").value("2026-12"));
        } finally {
            sessions.revoke(principal);
        }
    }

    /** 한국 자정에 산정한 추천은 예정 입고일과 구분하고 같은 시각이면 큰 ID부터 반환한다. */
    @Test
    void filtersHistoryByCalculationDayAndOrdersTiesById() throws Exception {
        long itemId = prepareFivePerDay(3);
        RecommendationRequest request = new RecommendationRequest(itemId, TODAY.plusDays(1));
        RecommendationResponse first = execution.recommend(owner(), storeId, request);
        RecommendationResponse second = execution.recommend(owner(), storeId, request);
        entityManager.flush();
        entityManager.clear();

        AccountPrincipal principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        try {
            String bearer = "Bearer " + tokens.issue(principal).accessToken();
            String path = "/api/stores/{storeId}/recommendations";
            // 두 건 모두 한국 업무일의 시작 시각에 해당하며 UTC 날짜는 전날이다.
            for (int page = 0; page < 2; page++) {
                mvc.perform(get(path, storeId).header("Authorization", bearer)
                                .param("itemId", Long.toString(itemId))
                                .param("fromDate", TODAY.toString()).param("toDate", TODAY.toString())
                                .param("page", Integer.toString(page)).param("size", "1"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.totalElements").value(2))
                        .andExpect(jsonPath("$.data.page").value(page))
                        .andExpect(jsonPath("$.data.size").value(1))
                        .andExpect(jsonPath("$.data.items.length()").value(1))
                        .andExpect(jsonPath("$.data.items[0].id").value(page == 0 ? second.id() : first.id()));
            }
            // 종료일 다음 날 00시부터는 전날 조회에 포함되지 않는다.
            mvc.perform(get(path, storeId).header("Authorization", bearer)
                            .param("toDate", TODAY.minusDays(1).toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.items").isEmpty())
                    .andExpect(jsonPath("$.data.totalElements").value(0));
        } finally {
            sessions.revoke(principal);
        }
    }

    @Test
    void searchesDeletedOrderItemsWithoutRecommendationsByLiteralName() throws Exception {
        long item = createItem(storeId, "우유 100%");
        createItem(storeId, "우유 1000");
        createItem(otherStoreId, "우유 100%");
        jdbc.update("""
                INSERT INTO supplier (owner_id, name, created_at, updated_at)
                VALUES (?, '추세 거래처', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, ownerId);
        jdbc.update("""
                INSERT INTO purchase_order (store_id, supplier_id, ordered_on, created_at, updated_at)
                SELECT ?, id, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6) FROM supplier WHERE owner_id = ?
                """, storeId, TODAY, ownerId);
        jdbc.update("""
                INSERT INTO purchase_order_line (purchase_order_id, item_id, quantity, base_unit)
                SELECT id, ?, 7, 'EA' FROM purchase_order WHERE store_id = ?
                """, item, storeId);
        jdbc.update("UPDATE item SET deleted_at = UTC_TIMESTAMP(6) WHERE id = ?", item);
        entityManager.clear();
        AccountPrincipal principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        try {
            String bearer = "Bearer " + tokens.issue(principal).accessToken();
            String path = "/api/stores/{storeId}/recommendations/items";
            mvc.perform(get(path, storeId).header("Authorization", bearer)
                            .param("purpose", "TREND").param("keyword", " 100% "))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.items[0].itemId").value(item))
                    .andExpect(jsonPath("$.data.items[0].itemDeletedAt").isNotEmpty());
            assertTrend(bearer, item, 7);
            mvc.perform(get(path, storeId).header("Authorization", bearer).param("keyword", "100%"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(0));
            mvc.perform(get(path, storeId).header("Authorization", bearer).param("purpose", "UNKNOWN"))
                    .andExpect(status().isBadRequest());
            mvc.perform(get(path, storeId).header("Authorization", bearer).param("keyword", "가".repeat(151)))
                    .andExpect(status().isBadRequest());
            jdbc.update("UPDATE purchase_order SET deleted_at = UTC_TIMESTAMP(6) WHERE store_id = ?", storeId);
            mvc.perform(get(path, storeId).header("Authorization", bearer).param("purpose", "TREND"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.items[0].itemName").value("우유 1000"));
        } finally {
            sessions.revoke(principal);
        }
    }

    /** 같은 이름의 재등록 품목과 삭제된 두 품목을 구분하며 이력이 없는 삭제 품목은 제외한다. */
    @Test
    void searchesDeletedItemsAcrossPagesWithoutDuplicatingSnapshots() throws Exception {
        long first = prepareFivePerDay(3);
        long second = createItem(storeId, "우유");
        long unused = createItem(storeId, "미사용");
        createItem(otherStoreId, "다른 점포");
        jdbc.update("UPDATE item SET created_at = ? WHERE id = ?", TODAY.minusDays(20).atStartOfDay(), second);
        jdbc.update("""
                INSERT INTO stock_receipt_line (stock_receipt_id, item_id, quantity)
                SELECT id, ?, 1 FROM stock_receipt WHERE store_id = ?
                """, second, storeId);
        for (long item : List.of(first, first, second)) {
            execution.recommend(owner(), storeId, new RecommendationRequest(item, TODAY.plusDays(1)));
        }
        entityManager.flush();
        jdbc.update("UPDATE item SET deleted_at = UTC_TIMESTAMP(6) WHERE id IN (?, ?, ?)", first, second, unused);
        entityManager.clear();
        jdbc.update("INSERT INTO item(store_id, name, base_unit, item_kind, created_at, updated_at) "
                + "VALUES (?, '추천 품목', 'EA', 'RETAIL', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))", storeId);
        AccountPrincipal principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        try {
            String bearer = "Bearer " + tokens.issue(principal).accessToken();
            String path = "/api/stores/{storeId}/recommendations";
            mvc.perform(get(path + "/items", storeId).header("Authorization", bearer).param("size", "2"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(3))
                    .andExpect(jsonPath("$.data.items[0].itemName").value("추천 품목"))
                    .andExpect(jsonPath("$.data.items[0].itemDeletedAt").value(org.hamcrest.Matchers.nullValue()))
                    .andExpect(jsonPath("$.data.items[1].itemId").value(second))
                    .andExpect(jsonPath("$.data.items[1].itemName").value("우유"))
                    .andExpect(jsonPath("$.data.items[1].itemDeletedAt").isNotEmpty());
            mvc.perform(get(path + "/items", storeId).header("Authorization", bearer)
                            .param("page", "1").param("size", "2"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.items.length()").value(1))
                    .andExpect(jsonPath("$.data.items[0].itemId").value(first))
                    .andExpect(jsonPath("$.data.items[0].itemDeletedAt").isNotEmpty());
            for (long item : List.of(first, second)) {
                mvc.perform(get(path, storeId).header("Authorization", bearer).param("itemId", Long.toString(item)))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.totalElements").value(item == first ? 2 : 1))
                        .andExpect(jsonPath("$.data.items[0].itemName").value(item == first ? "추천 품목" : "우유"))
                        .andExpect(jsonPath("$.data.items[0].itemDeletedAt").isNotEmpty());
            }
        } finally {
            sessions.revoke(principal);
        }
    }

    /** 설정 변경과 논리 삭제 후에도 상세는 산정 당시의 모든 근거와 저장된 설명을 반환한다. */
    @Test
    void readsOriginalSnapshotAfterSettingsChangeAndItemDeletion() throws Exception {
        long itemId = prepareFivePerDay(3);
        RecommendationResponse saved = execution.recommend(
                owner(), storeId, new RecommendationRequest(itemId, TODAY.plusDays(1)));
        entityManager.flush();
        String explanation = "산정 당시 저장한 설명";
        assertThat(jdbc.update("UPDATE recommendation_snapshot SET ai_explanation=? WHERE id=?",
                explanation, saved.id())).isOne();
        assertThat(jdbc.update("UPDATE item_reorder_setting SET coverage_days=7 WHERE item_id=?",
                itemId)).isOne();
        assertThat(jdbc.update("UPDATE item SET deleted_at=UTC_TIMESTAMP(6) WHERE id=?", itemId)).isOne();
        // 영속성 컨텍스트의 기존 객체 대신 DB에서 다시 읽도록 한다.
        entityManager.clear();

        AccountPrincipal principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        try {
            String bearer = "Bearer " + tokens.issue(principal).accessToken();
            String path = "/api/stores/{storeId}/recommendations/{id}";
            // 같은 점주가 소유한 다른 점포의 경로로도 조회할 수 없다.
            mvc.perform(get(path, otherStoreId, saved.id()).header("Authorization", bearer))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
            byte[] body = mvc.perform(get(path, storeId, saved.id()).header("Authorization", bearer))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
            JsonNode expected = mapper.readTree(mapper.writeValueAsBytes(saved.withAiExplanation(explanation)));
            ObjectNode data = (tools.jackson.databind.node.ObjectNode) mapper.readTree(body).get("data");
            assertThat(data.remove("itemName").stringValue()).isEqualTo("추천 품목");
            assertThat(data.remove("itemDeletedAt").stringValue()).isNotBlank();
            assertThat(data).isEqualTo(expected);
            verifyNoInteractions(model);
        } finally {
            sessions.revoke(principal);
        }
    }

    /** 대시보드 권한이 있는 소속 점원에게도 점주 전용 조회를 허용하지 않는다. */
    @Test
    void rejectsAssignedStaffFromRecommendationHistoryAndOrderTrend() throws Exception {
        long staffId = createAssignedStaff();
        long itemId = prepareFivePerDay(3);
        RecommendationResponse saved = execution.recommend(owner(), storeId,
                new RecommendationRequest(itemId, TODAY.plusDays(1)));
        AccountPrincipal staff = sessions.start(staffId, AccountRole.STAFF).principal();
        try {
            String bearer = "Bearer " + tokens.issue(staff).accessToken();
            for (String path : List.of("/recommendations", "/recommendations/items", "/recommendations/" + saved.id(),
                    "/items/" + itemId + "/order-trend")) {
                mvc.perform(get("/api/stores/{storeId}" + path, storeId).header("Authorization", bearer))
                        .andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
            }
        } finally {
            sessions.revoke(staff);
        }
    }

    /** 다른 점주에게 소유 범위 밖의 점포와 이력이 존재하는지 노출하지 않는다. */
    @Test
    void deniesAnotherOwnerOnAllReadEndpoints() throws Exception {
        long itemId = prepareFivePerDay(3);
        long snapshotId = execution.recommend(owner(), storeId,
                new RecommendationRequest(itemId, TODAY.plusDays(1))).id();
        // 인증 필터가 읽을 수 있도록 두 번째 계정만 별도 커밋하고 종료 시 회수한다.
        String email = UUID.randomUUID() + "@example.test";
        TransactionTemplate independent = new TransactionTemplate(transactions);
        independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        long otherOwner = independent.execute(status -> {
            jdbc.update("""
                    INSERT INTO owner(id, email,signup_method,password_hash,display_name,created_at,updated_at)
                    VALUES (?, ?,'EMAIL','unused','다른 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                    """, OwnerFixture.nextId(jdbc), email);
            return jdbc.queryForObject("SELECT id FROM owner WHERE email=?", Long.class, email);
        });
        try {
            AccountPrincipal principal = sessions.start(otherOwner, AccountRole.OWNER).principal();
            try {
                String bearer = "Bearer " + tokens.issue(principal).accessToken();
                for (String path : List.of("/recommendations", "/recommendations/items", "/recommendations/" + snapshotId,
                        "/items/" + itemId + "/order-trend")) {
                    mvc.perform(get("/api/stores/{storeId}" + path, storeId).header("Authorization", bearer))
                            .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
                }
            } finally {
                sessions.revoke(principal);
            }
        } finally {
            independent.executeWithoutResult(status -> jdbc.update("DELETE FROM owner WHERE id=?", otherOwner));
        }
    }

    /** 같은 점포의 두 품목을 구분하고 필터 결과의 마지막 페이지 밖에서도 전체 건수를 유지한다. */
    @Test
    void keepsFilteredCountOnEmptyPage() throws Exception {
        long first = prepareFivePerDay(3);
        long second = createItem(storeId, "두 번째 품목");
        long id = execution.recommend(owner(), storeId, new RecommendationRequest(first, TODAY.plusDays(1))).id();
        entityManager.flush();
        // 두 번째 품목에도 동일 시각의 스냅샷을 넣어 품목 필터가 빠지면 검증이 실패하게 한다.
        assertThat(jdbc.update("""
                INSERT INTO recommendation_snapshot(item_id,calculated_at,expected_receipt_on,target_month,
                        recommended_quantity,source_type,calculation_input,result_details)
                SELECT ?,calculated_at,expected_receipt_on,target_month,recommended_quantity,source_type,
                       calculation_input,result_details FROM recommendation_snapshot WHERE id=?
                """, second, id)).isOne();
        entityManager.clear();
        AccountPrincipal principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        try {
            String bearer = "Bearer " + tokens.issue(principal).accessToken();
            String path = "/api/stores/{storeId}/recommendations";
            mvc.perform(get(path, storeId).header("Authorization", bearer))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(2))
                    .andExpect(jsonPath("$.data.items[0].itemId").value(second))
                    .andExpect(jsonPath("$.data.items[1].itemId").value(first));
            mvc.perform(get(path, storeId).header("Authorization", bearer).param("itemId", Long.toString(first)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.items[0].id").value(id));
            mvc.perform(get(path, storeId).header("Authorization", bearer).param("itemId", Long.toString(first))
                            .param("size", "1").param("page", "1"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.items").isEmpty());
        } finally {
            sessions.revoke(principal);
        }
    }
}
