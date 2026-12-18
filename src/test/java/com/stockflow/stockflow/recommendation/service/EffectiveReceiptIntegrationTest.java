package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.inventory.dto.StockRevisionRequest;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.repository.StockReceiptLineRepository;
import com.stockflow.stockflow.inventory.service.StockRevisionService;
import com.stockflow.stockflow.recommendation.AreaUsageReferenceFixture;
import com.stockflow.stockflow.recommendation.dto.RecommendationRequest;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse;
import com.stockflow.stockflow.recommendation.enums.RecommendationDataSource;
import com.stockflow.stockflow.recommendation.service.RecommendationSettings.ItemMapping;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** 실제 입고·정정·취소 API를 거쳐 추천 판정과 저장된 근거가 같은 횟수를 사용하는지 검증한다. */
class EffectiveReceiptIntegrationTest extends RecommendationIntegrationSupport {
    @Autowired private StockReceiptLineRepository lines;
    @Autowired private StockRevisionService revisions;
    @MockitoSpyBean private ItemReorderSettingService reorderSettings;
    @MockitoSpyBean private RecommendationSettings settings;
    private AccountPrincipal principal;
    private String bearer;
    private long itemId;

    /** 관측일은 7일로 고정하고 실입고 횟수만 바꾼다. */
    @BeforeEach
    void prepareItem() {
        itemId = createItem(storeId);
        for (int day = 1; day <= 7; day++) {
            jdbc.update("""
                    INSERT INTO store_usage_day(store_id,business_date,closed_at,created_at,updated_at)
                    VALUES (?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                    """, storeId, TODAY.minusDays(day));
        }
        principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        bearer = "Bearer " + tokens.issue(principal).accessToken();
    }

    @AfterEach
    void revokeSession() {
        if (principal != null) {
            sessions.revoke(principal);
        }
    }

    /** 현재고 조회와 횟수 집계 사이에 취소가 커밋돼도 서로 다른 시점의 값을 섞지 않는다. */
    @Test
    void keepsConsistentSnapshotWhenCancellationCommitsDuringRecommendation() throws Exception {
        long receiptId = receiveTen();
        // 두 서비스가 각자 트랜잭션을 열도록 준비한 데이터만 먼저 커밋한다.
        TestTransaction.flagForCommit();
        TestTransaction.end();
        try (ExecutorService worker = Executors.newSingleThreadExecutor()) {
            // 현재고를 읽은 직후 호출되는 설정 조회에서 한 번만 대기한다.
            // 별도 스레드의 실제 취소 트랜잭션이 끝나야 추천이 입고 횟수를 조회한다.
            doAnswer(invocation -> {
                worker.submit(() -> revisions.cancelReceipt(principal, storeId, receiptId,
                        new StockRevisionRequest.Cancellation("추천 산정 중 전체 취소")))
                        .get(10, TimeUnit.SECONDS);
                return invocation.callRealMethod();
            }).doCallRealMethod().when(reorderSettings).getForItem(any(Item.class));

            RecommendationRequest request = new RecommendationRequest(itemId, TODAY.plusDays(1));
            RecommendationResponse result = execution.recommend(principal, storeId, request);

            // 시작 재고 5개에 10개씩 10회 입고한 시점의 근거가 응답과 DB에 함께 남아야 한다.
            assertThat(result.sourceType()).isEqualTo(RecommendationDataSource.STORE_HISTORY);
            assertThat(result.calculation().currentStock()).isEqualTo(105);
            assertThat(result.calculation().receiptCount()).isEqualTo(10);
            assertSnapshot(result.id(), "STORE_HISTORY", 10);
            assertThat(jdbc.queryForObject("""
                    SELECT calculation_input->>'$.currentStock' FROM recommendation_snapshot WHERE id=?
                    """, Long.class, result.id())).isEqualTo(105);

            // 커밋 이후 새 조회는 취소된 10개와 입고 1건을 모두 제외해야 한다.
            assertThat(jdbc.queryForObject("SELECT quantity FROM stock_balance WHERE item_id=?",
                    Long.class, itemId)).isEqualTo(95);
            assertThat(lines.countOriginalReceipts(storeId, itemId)).isEqualTo(9);
            assertThat(execution.recommend(principal, storeId, request).sourceType())
                    .isEqualTo(RecommendationDataSource.NONE);
        } finally {
            // 테스트 롤백 밖에서 커밋한 이 품목의 데이터만 외래키 참조 순서대로 정리한다.
            new TransactionTemplate(transactions).executeWithoutResult(status -> {
                jdbc.update("DELETE FROM recommendation_snapshot WHERE item_id=?", itemId);
                jdbc.update("""
                        DELETE FROM stock_movement WHERE stock_balance_id IN
                            (SELECT id FROM stock_balance WHERE item_id=?) AND revises_movement_id IS NOT NULL
                        """, itemId);
                jdbc.update("""
                        DELETE FROM stock_movement WHERE stock_balance_id IN
                            (SELECT id FROM stock_balance WHERE item_id=?)
                        """, itemId);
                jdbc.update("DELETE FROM stock_receipt_line WHERE item_id=?", itemId);
                jdbc.update("DELETE FROM stock_receipt WHERE store_id=?", storeId);
                jdbc.update("DELETE FROM stock_balance WHERE item_id=?", itemId);
                jdbc.update("DELETE FROM item WHERE id=?", itemId);
                jdbc.update("DELETE FROM store_usage_day WHERE store_id=?", storeId);
            });
        }
    }

    /** 수량 정정 후에도 10회이며 취소·재입고 시 9회와 10회로 전환한다. */
    @Test
    void switchesSourceWithoutRewritingEarlierSnapshots() throws Exception {
        // 테스트 점포의 품목 대응만 지정하고 실제 상권 자료 조회와 비교를 실행한다.
        String area = "TEST_REC186_" + storeId;
        AreaUsageReferenceFixture.insert(jdbc, area);
        jdbc.update("UPDATE store SET area_code=?, sales_band='TIER_MID', size_band='MEDIUM_STANDARD' WHERE id=?",
                area, storeId);
        long referenceId = jdbc.queryForObject("""
                SELECT id FROM area_usage_reference WHERE area_code=? AND item_key='CUP_TAKEOUT_14OZ'
                AND sales_band='TIER_MID' AND size_band='MEDIUM_STANDARD'
                """, Long.class, area);
        doReturn(Optional.of(new ItemMapping(storeId, itemId, "CUP_TAKEOUT_14OZ", referenceId)))
                .when(settings).findMapping(storeId, itemId);
        long receiptId = receiveTen();
        long lineId = jdbc.queryForObject("SELECT id FROM stock_receipt_line WHERE stock_receipt_id=?",
                Long.class, receiptId);
        for (int quantity : new int[]{8, 6}) {
            send(storeId, "/receipts/" + receiptId + "/lines/" + lineId + "/corrections",
                    "{\"quantity\":%d,\"reason\":\"입고 수량 재확인\"}".formatted(quantity), 201);
        }
        long original = assertRecommendation("STORE_HISTORY", 10);
        cancel(receiptId);
        long fallback = assertRecommendation("AREA_REFERENCE", 9);
        assertThat(fallback).isNotEqualTo(original);
        receive(storeId, itemId);
        assertRecommendation("STORE_HISTORY", 10);
        // 과거 이력은 이후 취소와 신규 입고의 영향을 받지 않는다.
        assertSnapshot(original, "STORE_HISTORY", 10);
        assertSnapshot(fallback, "AREA_REFERENCE", 9);
    }

    /** 상권 대응이 없으면 취소 후 산출 불가 사유만 반환하고 이력을 추가하지 않는다. */
    @Test
    void returnsNoneWithoutComparableAreaAfterCancellation() throws Exception {
        long receiptId = receiveTen();
        long original = assertRecommendation("STORE_HISTORY", 10);
        cancel(receiptId);
        JsonNode data = recommend(200);
        assertThat(data.get("sourceType").stringValue()).isEqualTo("NONE");
        for (String field : new String[]{"id", "recommendedQuantity", "calculation"}) {
            assertThat(data.get(field).isNull()).isTrue();
        }
        assertThat(data.get("explanation").stringValue()).isNotBlank();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM recommendation_snapshot WHERE item_id=?",
                Long.class, itemId)).isOne();
        assertSnapshot(original, "STORE_HISTORY", 10);
    }

    /** 한 입고의 두 상세만 한 번씩 제외하고 같은 점포의 다른 품목과 다른 점포는 유지한다. */
    @Test
    void excludesOnlyCancelledLinesWithinTheirStore() throws Exception {
        long second = createItem(storeId, "함께 입고");
        long unrelated = createItem(storeId, "별도 입고");
        long other = createItem(otherStoreId);
        receive(storeId, itemId);
        receive(storeId, unrelated);
        receive(otherStoreId, other);
        long shared = receive(storeId, itemId, second);
        assertThat(lines.countOriginalReceipts(storeId, itemId)).isEqualTo(2);
        assertThat(lines.countOriginalReceipts(storeId, second)).isOne();
        cancel(shared);
        assertThat(lines.countOriginalReceipts(storeId, itemId)).isOne();
        assertThat(lines.countOriginalReceipts(storeId, second)).isZero();
        assertThat(lines.countOriginalReceipts(storeId, unrelated)).isOne();
        assertThat(lines.countOriginalReceipts(otherStoreId, other)).isOne();
    }

    /** 동일 시각에도 서로 다른 원본 입고 ID를 기준으로 센다. */
    private long receiveTen() throws Exception {
        for (int i = 0; i < 9; i++) {
            receive(storeId, itemId);
        }
        return receive(storeId, itemId);
    }

    private long receive(long store, long... ids) throws Exception {
        ObjectNode body = mapper.createObjectNode();
        body.put("receivedAt", TODAY.minusDays(1) + "T09:00:00+09:00");
        ArrayNode items = body.putArray("items");
        for (long id : ids) {
            items.addObject().put("itemId", id).put("quantity", 10);
        }
        return send(store, "/receipts", mapper.writeValueAsString(body), 201).get("id").longValue();
    }

    private void cancel(long receiptId) throws Exception {
        send(storeId, "/receipts/" + receiptId + "/cancellations", "{\"reason\":\"입고 전체 취소\"}", 201);
    }

    private JsonNode recommend(int expectedStatus) throws Exception {
        return send(storeId, "/recommendations",
                "{\"itemId\":%d,\"expectedReceiptOn\":\"%s\"}".formatted(itemId, TODAY), expectedStatus);
    }

    /** 응답과 DB에 저장된 횟수·출처를 별도로 비교한다. */
    private long assertRecommendation(String source, int count) throws Exception {
        JsonNode data = recommend(201);
        assertThat(data.get("sourceType").stringValue()).isEqualTo(source);
        assertThat(data.at("/calculation/receiptCount").intValue()).isEqualTo(count);
        assertThat(data.at("/calculation/observedDays").intValue()).isEqualTo(7);
        long id = data.get("id").longValue();
        assertSnapshot(id, source, count);
        return id;
    }

    private void assertSnapshot(long id, String source, int count) {
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM recommendation_snapshot WHERE id=? AND item_id=? AND source_type=?
                AND calculation_input->>'$.receiptCount'=?
                """, Long.class, id, itemId, source, Integer.toString(count))).isOne();
    }

    /** 다음 요청과 DB 검증이 실제 저장 결과를 읽도록 영속성 컨텍스트를 비운다. */
    private JsonNode send(long store, String path, String body, int expectedStatus) throws Exception {
        byte[] response = mvc.perform(post("/api/stores/{storeId}" + path, store)
                        .header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().is(expectedStatus)).andReturn().getResponse().getContentAsByteArray();
        entityManager.flush();
        entityManager.clear();
        return mapper.readTree(response).get("data");
    }
}
