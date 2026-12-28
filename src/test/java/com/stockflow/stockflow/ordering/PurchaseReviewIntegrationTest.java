package com.stockflow.stockflow.ordering;

import com.stockflow.stockflow._core.pagination.PaginationRequest;
import static org.assertj.core.api.Assertions.assertThat;
import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.ordering.service.PurchaseService;
import jakarta.persistence.EntityManagerFactory;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.ObjectMapper;

/** MySQL의 실제 트랜잭션으로 리뷰의 경합과 조회 횟수를 검증한다. */
@SpringBootTest(properties = {"spring.jpa.properties.hibernate.generate_statistics=true", "spring.jpa.properties.hibernate.session_factory.statement_inspector=com.stockflow.stockflow.ordering.PurchaseReviewIntegrationTest$LockInspector", "logging.level.org.hibernate.stat=OFF", "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF"})
@AutoConfigureMockMvc
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class PurchaseReviewIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired PurchaseService purchases;
    @Autowired EntityManagerFactory factory;
    @Autowired ObjectMapper json;

    private long owner, store, low, high, supplierA, supplierB;
    private String auth;
    private AccountPrincipal principal;
    private final boolean baseline = "true".equals(System.getenv("PURCHASE_REVIEW_BASELINE"));

    @BeforeEach
    void fixture() {
        String key = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO owner(email,signup_method,password_hash,display_name,created_at,updated_at) VALUES (?,'EMAIL','x','리뷰',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",key+"@example.test");
        owner=jdbc.queryForObject("SELECT id FROM owner WHERE email=?",Long.class,key+"@example.test");
        jdbc.update("INSERT INTO store(owner_id,name,created_at,updated_at) VALUES (?,'리뷰점포',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",owner);
        store=jdbc.queryForObject("SELECT id FROM store WHERE owner_id=?",Long.class,owner);
        jdbc.update("INSERT INTO payment(owner_id,provider_code,request_key,merchant_order_id,amount,status,requested_at,approved_at) VALUES (?,'KAKAOPAY',?,?,10000,'APPROVED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",owner,key,key);
        long payment=jdbc.queryForObject("SELECT id FROM payment WHERE request_key=?",Long.class,key);
        jdbc.update("INSERT INTO entitlement(owner_id,payment_id,acquired_at,starts_at,expires_at) VALUES (?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)-INTERVAL 1 DAY,UTC_TIMESTAMP(6)+INTERVAL 1 DAY)",owner,payment);
        for (String name : List.of("낮은품목","높은품목")) {
            jdbc.update("INSERT INTO item(store_id,name,base_unit,item_kind,created_at,updated_at) VALUES (?,?,'G','INGREDIENT',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",store,name);
        }
        low=jdbc.queryForObject("SELECT MIN(id) FROM item WHERE store_id=?",Long.class,store);
        high=jdbc.queryForObject("SELECT MAX(id) FROM item WHERE store_id=?",Long.class,store);
        jdbc.update("INSERT INTO stock_balance(store_id,item_id,quantity,version,created_at,updated_at) SELECT store_id,id,0,0,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6) FROM item WHERE store_id=?",store);
        principal=sessions.start(owner,AccountRole.OWNER).principal();
        auth="Bearer "+tokens.issue(principal).accessToken();
        supplierA=purchases.createSupplier(principal,"거래처 A",null).id();
        supplierB=purchases.createSupplier(principal,"거래처 B",null).id();
    }
    private String path() { return "/api/stores/"+store+"/orders"; }
    private String body(long supplier, boolean reverse) {
        return "{\"supplierId\":%d,\"orderedOn\":\"2026-12-08\",\"items\":[{\"itemId\":%d,\"quantity\":3},{\"itemId\":%d,\"quantity\":7}]}".formatted(supplier,reverse?high:low,reverse?low:high);
    }
    private int request(String method,String path,String body) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.request(org.springframework.http.HttpMethod.valueOf(method),path)
            .header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(body==null?"":body)).andReturn().getResponse().getStatus();
    }
    private List<Integer> parallel(Callable<Integer> first,Callable<Integer> second) throws Exception {
        CountDownLatch start=new CountDownLatch(1);
        try (ExecutorService pool=Executors.newFixedThreadPool(2)) {
            Future<Integer> a=pool.submit(()->{start.await();return first.call();});
            Future<Integer> b=pool.submit(()->{start.await();return second.call();});
            start.countDown();
            return List.of(a.get(30,TimeUnit.SECONDS),b.get(30,TimeUnit.SECONDS));
        }
    }
    /** SQL을 바꾸지 않고 두 번째 품목 잠금 직전의 스케줄만 조정한다. */
    public static class LockInspector implements org.hibernate.resource.jdbc.spi.StatementInspector {
        static volatile CyclicBarrier gate;
        static volatile boolean baselineMode;
        static final ThreadLocal<Integer> calls=ThreadLocal.withInitial(()->0);
        @Override public String inspect(String sql) {
            if (gate != null && sql.contains(" from item ") && sql.contains("for update")) {
                int count=calls.get()+1; calls.set(count);
                if(count==2) {
                    try {
                        if(baselineMode) gate.await(10,TimeUnit.SECONDS);
                        else Thread.sleep(100);
                    } catch(Exception exception) { throw new IllegalStateException(exception); }
                }
            }
            return sql;
        }
    }
    private void lockGate(boolean receipt) {
        LockInspector.baselineMode=baseline;
        LockInspector.gate=new CyclicBarrier(2);
    }
    @org.junit.jupiter.api.AfterEach
    void clearGate() { LockInspector.gate=null; LockInspector.calls.remove(); }
    @Test
    void reverseOrders() throws Exception {
        lockGate(false);
        List<Integer> statuses=parallel(()->request("POST",path(),body(supplierA,true)),()->request("POST",path(),body(supplierB,false)));
        System.out.println("역순 발주 상태="+statuses);
        if(baseline) assertThat(statuses).containsExactlyInAnyOrder(201,500);
        else assertThat(statuses).containsOnly(201);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order_line l JOIN purchase_order o ON o.id=l.purchase_order_id WHERE o.store_id=?",Long.class,store)).isEqualTo(baseline?2:4);
        if(!baseline) {
            PurchaseService.OrderView result=purchases.orders(principal,store,null,null,null, new PaginationRequest("0", "20")).items().stream().filter(o->o.supplierId()==supplierA).findFirst().orElseThrow();
            assertThat(result.items()).extracting(PurchaseService.Line::itemId).containsExactly(high,low);
            assertThat(result.items()).extracting(PurchaseService.Line::quantity).containsExactly(3L,7L);
        }
    }
    @Test
    void orderAndReceipt() throws Exception {
        lockGate(true);
        String receipt="{\"receivedAt\":\"2026-12-08T09:00:00+09:00\",\"items\":[{\"itemId\":%d,\"quantity\":5},{\"itemId\":%d,\"quantity\":9}]}".formatted(low,high);
        List<Integer> statuses=parallel(()->request("POST",path(),body(supplierA,true)),()->request("POST","/api/stores/"+store+"/receipts",receipt));
        System.out.println("발주·실입고 상태="+statuses);
        if(baseline) assertThat(statuses).containsExactlyInAnyOrder(201,500);
        else {
            assertThat(statuses).containsOnly(201);
            assertThat(jdbc.queryForObject("SELECT quantity FROM stock_balance WHERE item_id=?",Long.class,low)).isEqualTo(5);
            assertThat(jdbc.queryForObject("SELECT quantity FROM stock_balance WHERE item_id=?",Long.class,high)).isEqualTo(9);
        }
    }
    @Test
    void updateAndDelete() throws Exception {
        long id=purchases.saveOrder(principal,store,null,new PurchaseService.OrderInput(supplierA,LocalDate.of(2026,12,8),List.of(new PurchaseService.LineInput(low,3L),new PurchaseService.LineInput(high,7L)))).id();
        List<Integer> statuses=parallel(()->request("PUT",path()+"/"+id,body(supplierB,true)),()->request("DELETE",path()+"/"+id,null));
        assertThat(statuses.get(1)).isEqualTo(204);
        assertThat(statuses.get(0)).isIn(200,404);
        assertThat(jdbc.queryForObject("SELECT deleted_at IS NOT NULL FROM purchase_order WHERE id=?",Boolean.class,id)).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order_line WHERE purchase_order_id=?",Long.class,id)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT supplier_id FROM purchase_order WHERE id=?",Long.class,id)).isEqualTo(statuses.get(0)==200?supplierB:supplierA);
        System.out.println("동일 발주 수정·삭제 상태="+statuses);
    }
    @Test
    void supplierDeleteAndCreate() throws Exception {
        List<Integer> statuses=parallel(()->request("DELETE","/api/suppliers/"+supplierA,null),()->request("POST",path(),body(supplierA,true)));
        assertThat(statuses.get(0)).isEqualTo(204);
        assertThat(statuses.get(1)).isIn(201,400);
        long count=jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order WHERE store_id=?",Long.class,store);
        assertThat(count).isEqualTo(statuses.get(1)==201?1:0);
        if(count==1) assertThat(purchases.orders(principal,store,null,null,null, new PaginationRequest("0", "20")).items().getFirst().supplierName()).isEqualTo("거래처 A");
        System.out.println("거래처 삭제·발주 생성 상태="+statuses);
    }
    @Test
    void listSqlCount() {
        for(int i=0;i<20;i++) {
            long supplier=purchases.createSupplier(principal,"측정 거래처 "+i,null).id();
            purchases.saveOrder(principal,store,null,new PurchaseService.OrderInput(supplier,LocalDate.of(2026,12,8),List.of(new PurchaseService.LineInput(low,3L),new PurchaseService.LineInput(high,7L))));
        }
        org.hibernate.stat.Statistics statistics=factory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        PurchaseService.PageView<PurchaseService.OrderView> page=purchases.orders(principal,store,LocalDate.of(2026,12,8),LocalDate.of(2026,12,8),low, new PaginationRequest("0", "20"));
        long count=statistics.getPrepareStatementCount();
        assertThat(page.items()).hasSize(20);
        assertThat(page.totalElements()).isEqualTo(20);
        assertThat(page.items()).allSatisfy(o->assertThat(o.items()).hasSize(2));
        assertThat(page.items()).isSortedAccordingTo(Comparator.comparingLong(PurchaseService.OrderView::id).reversed());
        assertThat(page.items().getFirst().supplierName()).isEqualTo("측정 거래처 19");
        assertThat(page.items().getFirst().items()).extracting(PurchaseService.Line::itemName).containsExactly("낮은품목","높은품목");
        System.out.println("목록20건 SQL="+count+", baseline="+baseline);
        if(!baseline) assertThat(count).isLessThanOrEqualTo(5);
    }

    @Test
    void originalIndicesAndPageContents() throws Exception {
        assertThat(request("POST",path(),body(supplierA,true))).isEqualTo(201);
        assertThat(request("POST",path(),body(supplierB,false))).isEqualTo(201);
        String response=mvc.perform(MockMvcRequestBuilders.get(path()).param("fromDate","2026-12-08").param("toDate","2026-12-08")
            .param("itemId",Long.toString(low)).param("size","1").param("page","1").header("Authorization",auth)).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(response).get("data").get("totalElements").asLong()).isEqualTo(2);
        assertThat(json.readTree(response).get("data").get("items").get(0).get("supplierId").asLong()).isEqualTo(supplierA);
        assertThat(json.readTree(response).get("data").get("items").get(0).get("items").get(0).get("itemId").asLong()).isEqualTo(high);
        jdbc.update("UPDATE item SET deleted_at=UTC_TIMESTAMP(6) WHERE id=?",low);
        String failed=mvc.perform(MockMvcRequestBuilders.post(path()).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON)
            .content(body(supplierA,true))).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest()).andReturn().getResponse().getContentAsString();
        assertThat(json.readTree(failed).get("errors").get(0).get("field").asString()).isEqualTo("items[1].itemId");
    }

    /** 추천 수량을 수정해 등록해도 산정 이력과 현재고는 그대로 두고 실제 발주만 기록한다. */
    @Test
    void recordsAdjustedOrderWithoutChangingRecommendationOrStock() throws Exception {
        jdbc.update("UPDATE item SET name='원두' WHERE id=?", low);
        jdbc.update("UPDATE stock_balance SET quantity=700 WHERE item_id=?", low);
        jdbc.update("""
                INSERT INTO recommendation_snapshot(item_id,calculated_at,expected_receipt_on,target_month,
                        recommended_quantity,source_type,calculation_input,result_details)
                VALUES (?,UTC_TIMESTAMP(6),'2026-12-20','2027-01-01',5600,'STORE_HISTORY',JSON_OBJECT('unit','G'),JSON_OBJECT())
                """, low);
        String historyQuery = "SELECT * FROM recommendation_snapshot WHERE item_id=?";
        String stockQuery = "SELECT * FROM stock_balance WHERE item_id=?";
        List<Map<String, Object>> history = jdbc.queryForList(historyQuery, low);
        Map<String, Object> stock = jdbc.queryForMap(stockQuery, low);

        String input = """
                {"supplierId":%d,"orderedOn":"2026-12-14","items":[{"itemId":%d,"quantity":5000}]}
                """.formatted(supplierA, low);
        assertThat(request("POST", path(), input)).isEqualTo(201);

        // 발주 헤더와 상세를 각각 확인해 중복 생성 및 예정 입고일의 오사용을 검출한다.
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order WHERE store_id=?", Long.class, store))
                .isEqualTo(1L);
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM purchase_order o JOIN purchase_order_line l ON l.purchase_order_id=o.id
                WHERE o.store_id=? AND o.supplier_id=? AND o.ordered_on='2026-12-14'
                  AND l.item_id=? AND l.quantity=5000 AND l.base_unit='G'
                """, Long.class, store, supplierA, low)).isEqualTo(1L);
        assertThat(jdbc.queryForList(historyQuery, low)).isEqualTo(history);
        assertThat(jdbc.queryForMap(stockQuery, low)).isEqualTo(stock);
    }

    @Test
    void unitsSnapshotAfterItemChangeAndDeletion() throws Exception {
        String input = "{\"supplierId\":%d,\"orderedOn\":\"2026-12-08\",\"items\":[{\"itemId\":%d,\"quantity\":500}]}".formatted(supplierA, low);
        String created = mvc.perform(MockMvcRequestBuilders.post(path()).header("Authorization", auth).contentType(MediaType.APPLICATION_JSON).content(input))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isCreated())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.items[0].baseUnit").value("G"))
            .andReturn().getResponse().getContentAsString();
        long id = json.readTree(created).get("data").get("id").asLong();
        String changed = "{\"name\":\"낮은품목\",\"baseUnit\":\"ML\",\"itemKind\":\"INGREDIENT\",\"defaultSaleUnitPrice\":null,\"shortageThreshold\":null,\"overstockThreshold\":null}";
        assertThat(request("PUT", "/api/stores/"+store+"/items/"+low, changed)).isEqualTo(200);
        for (int i=0; i<2; i++) {
            mvc.perform(MockMvcRequestBuilders.get(path()).header("Authorization",auth))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.items[0].items[0].baseUnit").value("G"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.items[0].items[0].quantity").value(500));
            mvc.perform(MockMvcRequestBuilders.get(path()+"/"+id).header("Authorization",auth))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.items[0].baseUnit").value("G"));
            if (i==0) assertThat(request("DELETE","/api/stores/"+store+"/items/"+low,null)).isEqualTo(204);
        }
    }

    @Test
    void unitsPreserveNewAndUnknownReject() throws Exception {
        PurchaseService.OrderView original = purchases.saveOrder(principal,store,null,new PurchaseService.OrderInput(supplierA,LocalDate.of(2026,12,8),List.of(new PurchaseService.LineInput(low,500L))));
        jdbc.update("UPDATE item SET base_unit='ML' WHERE store_id=?",store);
        PurchaseService.OrderView updated = purchases.saveOrder(principal,store,original.id(),new PurchaseService.OrderInput(supplierA,LocalDate.of(2026,12,8),List.of(new PurchaseService.LineInput(low,500L),new PurchaseService.LineInput(high,7L))));
        assertThat(updated.items()).extracting(line->line.baseUnit().name()).containsExactly("G","ML");
        jdbc.update("UPDATE purchase_order_line SET base_unit=NULL WHERE purchase_order_id=? AND item_id=?",original.id(),low);
        String invalid="{\"supplierId\":%d,\"orderedOn\":\"2026-12-09\",\"items\":[{\"itemId\":%d,\"quantity\":8},{\"itemId\":%d,\"quantity\":501}]}".formatted(supplierB,high,low);
        mvc.perform(MockMvcRequestBuilders.put(path()+"/"+original.id()).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(invalid))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.code").value("VALIDATION_FAILED"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.errors[0].field").value("items[1].quantity"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.errors[0].code").value("INVALID_VALUE"));
        PurchaseService.OrderView unchanged=purchases.order(principal,store,original.id());
        assertThat(unchanged.supplierId()).isEqualTo(supplierA);
        assertThat(unchanged.orderedOn()).isEqualTo(original.orderedOn());
        assertThat(unchanged.items()).extracting(PurchaseService.Line::quantity).containsExactly(500L,7L);
        assertThat(unchanged.items().getFirst().baseUnit()).isNull();
        PurchaseService.OrderView kept=purchases.saveOrder(principal,store,original.id(),new PurchaseService.OrderInput(supplierA,original.orderedOn(),List.of(new PurchaseService.LineInput(low,500L),new PurchaseService.LineInput(high,9L))));
        assertThat(kept.items().getFirst().baseUnit()).isNull();
    }

    @Test
    void unitsFailureRollsBackHeaderLinesAndUnits() {
        PurchaseService.OrderView original=purchases.saveOrder(principal,store,null,new PurchaseService.OrderInput(supplierA,LocalDate.of(2026,12,8),List.of(new PurchaseService.LineInput(low,500L))));
        String constraint="purchase_unit_failure_"+store;
        jdbc.execute("ALTER TABLE purchase_order_line ADD CONSTRAINT "+constraint+" CHECK (purchase_order_id <> "+original.id()+" OR quantity <> 900)");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(()->purchases.saveOrder(principal,store,original.id(),new PurchaseService.OrderInput(supplierB,LocalDate.of(2026,12,9),List.of(new PurchaseService.LineInput(low,900L),new PurchaseService.LineInput(high,7L))))).isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class).hasMessageContaining(constraint);
        } finally { jdbc.execute("ALTER TABLE purchase_order_line DROP CHECK "+constraint); }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS WHERE CONSTRAINT_SCHEMA=DATABASE() AND CONSTRAINT_NAME=?",Long.class,constraint)).isZero();
        assertThat(purchases.order(principal,store,original.id())).isEqualTo(original);
    }

    @Test
    void unitsMigrationKeepsLegacyUnknown() throws Exception {
        String table="purchase_unit_legacy_"+store;
        jdbc.execute("CREATE TABLE "+table+" (id BIGINT PRIMARY KEY, quantity BIGINT NOT NULL)");
        try {
            jdbc.execute("INSERT INTO "+table+" VALUES(1,500)");
            String script=new org.springframework.core.io.ClassPathResource("db/migration/V006__purchase_order_line_base_unit.sql").getContentAsString(java.nio.charset.StandardCharsets.UTF_8)
                .replace("purchase_order_line",table);
            for(String statement:script.split(";")) if(!statement.isBlank()) jdbc.execute(statement);
            assertThat(jdbc.queryForMap("SELECT * FROM "+table+" WHERE id=1").get("base_unit")).isNull();
            org.assertj.core.api.Assertions.assertThatThrownBy(()->jdbc.execute("UPDATE "+table+" SET base_unit='PACK'")).isInstanceOf(RuntimeException.class);
        } finally { jdbc.execute("DROP TABLE "+table); }
    }
}
