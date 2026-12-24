package com.stockflow.stockflow.recommendation;

import com.stockflow.stockflow.account.OwnerFixture;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.recommendation.service.DashboardService;
import jakarta.persistence.EntityManagerFactory;
import java.time.*;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** 실제 판매·정정·취소 API와 MySQL 집계 및 최신 인가를 검증한다. */
@SpringBootTest(properties={"spring.jpa.properties.hibernate.generate_statistics=true","logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF"})
@AutoConfigureMockMvc
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named="RUN_FOUNDATION_INTEGRATION",matches="true")
class DashboardApiIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired DashboardService dashboard;
    @Autowired EntityManagerFactory factory;
    @org.springframework.boot.test.context.TestConfiguration
    static class ClockConfiguration {
        @org.springframework.context.annotation.Bean
        @org.springframework.context.annotation.Primary
        MutableClock dashboardTestClock() { return new MutableClock(); }
    }
    static class MutableClock extends Clock {
        final AtomicReference<Instant> now;
        final ZoneId zone;
        MutableClock() { this(new AtomicReference<>(Instant.parse("2026-11-30T14:59:59Z")),ZoneOffset.UTC); }
        MutableClock(AtomicReference<Instant> now,ZoneId zone) { this.now=now;this.zone=zone; }
        @Override public Instant instant() { return now.get(); }
        @Override public ZoneId getZone() { return zone; }
        @Override public Clock withZone(ZoneId zone) { return new MutableClock(now,zone); }
    }
    @Autowired MutableClock clock;
    private long owner,store,otherStore,item,grams,millilitres;
    private AccountPrincipal principal;
    @BeforeEach
    void setup() {
        clock.now.set(Instant.parse("2026-11-30T14:59:59Z"));
        String email=UUID.randomUUID()+"@example.test";
        jdbc.update("INSERT INTO owner(id, email,signup_method,password_hash,display_name,created_at,updated_at) VALUES (?, ?,'EMAIL','x','통계 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", OwnerFixture.nextId(jdbc),email);
        owner=jdbc.queryForObject("SELECT id FROM owner WHERE email=?",Long.class,email);
        store=createStore(); otherStore=createStore();
        item=createItem(store,"판매품목","EA"); grams=createItem(store,"중량품목","G"); millilitres=createItem(store,"용량품목","ML");
        String key=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO payment(owner_id,provider_code,request_key,merchant_order_id,amount,status,requested_at,approved_at) VALUES (?,'KAKAOPAY',?,?,10000,'APPROVED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",owner,key,key);
        long payment=jdbc.queryForObject("SELECT id FROM payment WHERE request_key=?",Long.class,key);
        jdbc.update("INSERT INTO entitlement(owner_id,payment_id,acquired_at,starts_at,expires_at) VALUES (?,?,'2026-01-01','2026-01-01','2027-01-01')",owner,payment);
        principal=sessions.start(owner,AccountRole.OWNER).principal();
    }
    private long createStore() {
        String name=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO store(owner_id,name,created_at,updated_at) VALUES (?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",owner,name);
        return jdbc.queryForObject("SELECT id FROM store WHERE name=?",Long.class,name);
    }
    private long createItem(long storeId,String name,String unit) {
        jdbc.update("INSERT INTO item(store_id,name,base_unit,item_kind,default_sale_unit_price,created_at,updated_at) VALUES (?,?,?,'RETAIL',777,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",storeId,name,unit);
        long id=jdbc.queryForObject("SELECT id FROM item WHERE store_id=? AND name=? AND deleted_at IS NULL",Long.class,storeId,name);
        jdbc.update("INSERT INTO stock_balance(store_id,item_id,quantity,version,created_at,updated_at) VALUES (?,?,100,0,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",storeId,id);
        return id;
    }
    private String auth(AccountPrincipal user) { return "Bearer "+tokens.issue(user).accessToken(); }
    private String path(long storeId) { return "/api/stores/"+storeId+"/dashboard"; }
    private JsonNode getDashboard(long storeId,String from,String to) throws Exception {
        return json.readTree(mvc.perform(get(path(storeId)).param("fromMonth",from).param("toMonth",to).header("Authorization",auth(principal)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()).get("data").get("months");
    }
    private JsonNode postJson(String path,String body) throws Exception {
        return json.readTree(mvc.perform(post(path).header("Authorization",auth(principal)).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray()).get("data");
    }
    private long sale(long storeId,long id,long quantity,String amount) throws Exception {
        return postJson("/api/stores/"+storeId+"/sales","{\"itemId\":"+id+",\"quantity\":"+quantity+(amount==null?"":",\"amount\":"+amount)+"}").get("id").asLong();
    }
    @Test
    void preservesOriginalMonthAndAccumulatesMultipleCorrectionsAndCancellation() throws Exception {
        long sale=sale(store,item,3,"10000");
        clock.now.set(Instant.parse("2026-11-30T15:00:00Z")); // UTC는 11월, 한국 업무 월은 12월이다.
        String base="/api/stores/"+store+"/sales/"+sale;
        postJson(base+"/corrections","{\"quantity\":5,\"amount\":15000,\"reason\":\"첫 정정\"}");
        postJson(base+"/corrections","{\"quantity\":2,\"amount\":7000,\"reason\":\"다음 정정\"}");
        JsonNode corrected=getDashboard(store,"2026-11","2026-12");
        assertThat(corrected.get(0).get("revenue").asLong()).isEqualTo(10000);
        assertThat(corrected.get(1).get("revenue").asLong()).isEqualTo(-3000);
        assertThat(corrected.get(1).get("itemSales").get(0).get("quantity").asLong()).isEqualTo(-1);
        postJson(base+"/cancellations","{\"reason\":\"최종 취소\"}");
        JsonNode result=getDashboard(store,"2026-10","2026-12");
        assertThat(result.get(0).get("revenue").asLong()).isZero();
        assertThat(result.get(0).get("itemSales").isEmpty()).isTrue();
        assertThat(result.get(1).get("revenue").asLong()).isEqualTo(10000);
        assertThat(result.get(1).get("itemSales").get(0).get("quantity").asLong()).isEqualTo(3);
        assertThat(result.get(2).get("revenue").asLong()).isEqualTo(-10000);
        assertThat(result.get(2).get("itemSales").get(0).get("quantity").asLong()).isEqualTo(-3);
    }
    @Test
    void returnsCurrentNamesForInactiveAndSameNamedItemsWithoutExtraQueries() throws Exception {
        sale(store,item,3,"10000");
        jdbc.update("UPDATE item SET name='변경된 품목명',deleted_at=UTC_TIMESTAMP(6) WHERE id=?",item);
        long sameName=createItem(store,"변경된 품목명","EA");
        sale(store,sameName,5,"5000");
        JsonNode values=getDashboard(store,"2026-11","2026-11").get(0).get("itemSales");
        assertThat(values.size()).isEqualTo(2);
        assertThat(values.get(0).get("itemId").asLong()).isEqualTo(item);
        assertThat(values.get(1).get("itemId").asLong()).isEqualTo(sameName);
        assertThat(values.get(0).path("itemName").asString()).isEqualTo("변경된 품목명");
        assertThat(values.get(1).path("itemName").asString()).isEqualTo("변경된 품목명");
        assertThat(values.get(0).get("quantity").asLong()).isEqualTo(3);
        assertThat(values.get(1).get("quantity").asLong()).isEqualTo(5);
        jdbc.update("UPDATE item SET name='비활성 품목의 현재 이름' WHERE id=?",item);
        JsonNode renamed=getDashboard(store,"2026-11","2026-11");
        assertThat(renamed.get(0).get("revenue").asLong()).isEqualTo(15000);
        assertThat(renamed.get(0).get("itemSales").get(0).path("itemName").asString()).isEqualTo("비활성 품목의 현재 이름");
        org.hibernate.stat.Statistics stats=factory.unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        dashboard.get(principal,store,"2026-10","2026-12");
        assertThat(stats.getPrepareStatementCount()).isEqualTo(2); // 소유 점포 검사 1회 + 집계 1회 유지
    }
    @Test
    void isolatesStoresAndUsesRecordedAmountsAndUnitsWithoutNPlusOne() throws Exception {
        sale(store,item,3,"10000"); sale(store,grams,4,null); sale(store,millilitres,2,"0");
        long otherItem=createItem(otherStore,"다른품목","EA"); sale(otherStore,otherItem,9,"99000");
        jdbc.update("UPDATE item SET default_sale_unit_price=999999 WHERE id=?",item);
        JsonNode result=getDashboard(store,"2026-11","2026-11");
        assertThat(result.get(0).get("revenue").asLong()).isEqualTo(10000);
        assertThat(result.get(0).get("itemSales").size()).isEqualTo(3);
        assertThat(result.get(0).get("itemSales").get(0).get("unit").asString()).isEqualTo("EA");
        assertThat(result.get(0).get("itemSales").get(1).get("unit").asString()).isEqualTo("G");
        assertThat(result.get(0).get("itemSales").get(2).get("unit").asString()).isEqualTo("ML");
        assertThat(result.get(0).get("itemSales").get(0).path("itemName").asString()).isEqualTo("판매품목");
        assertThat(result.get(0).get("itemSales").get(1).path("itemName").asString()).isEqualTo("중량품목");
        assertThat(result.get(0).get("itemSales").get(2).path("itemName").asString()).isEqualTo("용량품목");
        assertThat(getDashboard(otherStore,"2026-11","2026-11").get(0).get("revenue").asLong()).isEqualTo(99000);
        org.hibernate.stat.Statistics stats=factory.unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        dashboard.get(principal,store,"2026-11","2026-11");
        assertThat(stats.getPrepareStatementCount()).isEqualTo(2); // 소유 점포 검사 + 그룹 집계, Entity별 추가 조회 없음
    }
    @Test
    void excludesReceiptCorrectionsAndConsumption() throws Exception {
        sale(store,item,3,"10000");
        JsonNode receipt=postJson("/api/stores/"+store+"/receipts","{\"receivedAt\":\"2026-11-30T23:59:59+09:00\",\"items\":[{\"itemId\":"+item+",\"quantity\":10}]}");
        long receiptId=receipt.get("id").asLong();
        long lineId=jdbc.queryForObject("SELECT id FROM stock_receipt_line WHERE stock_receipt_id=?",Long.class,receiptId);
        postJson("/api/stores/"+store+"/receipts/"+receiptId+"/lines/"+lineId+"/corrections","{\"quantity\":12,\"reason\":\"입고 정정\"}");
        postJson("/api/stores/"+store+"/issues","{\"itemId\":"+item+",\"quantity\":5}");
        JsonNode result=getDashboard(store,"2026-11","2026-11");
        assertThat(result.get(0).get("revenue").asLong()).isEqualTo(10000);
        assertThat(result.get(0).get("itemSales").get(0).get("quantity").asLong()).isEqualTo(3);
    }
    @Test
    void defaultsToSixMonthsAndValidatesQueries() throws Exception {
        clock.now.set(Instant.parse("2026-11-30T15:00:00Z"));
        JsonNode months=json.readTree(mvc.perform(get(path(store)).header("Authorization",auth(principal))).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()).get("data").get("months");
        assertThat(months.size()).isEqualTo(6);
        assertThat(months.get(0).get("month").asString()).isEqualTo("2026-07");
        assertThat(months.get(5).get("month").asString()).isEqualTo("2026-12");
        for(JsonNode month:months) { assertThat(month.get("revenue").asLong()).isZero(); assertThat(month.get("itemSales").isEmpty()).isTrue(); }
        mvc.perform(get(path(store)).param("fromMonth","2026-01").header("Authorization",auth(principal))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(get(path(store)).param("fromMonth","2026-13").param("toMonth","2026-12").header("Authorization",auth(principal))).andExpect(status().isBadRequest());
        mvc.perform(get(path(store)).param("fromMonth","2026-12").param("toMonth","2026-01").header("Authorization",auth(principal))).andExpect(status().isBadRequest());
        mvc.perform(get(path(0)).header("Authorization",auth(principal))).andExpect(status().isBadRequest());
    }
    @Test
    void checksCurrentAssignmentDashboardPermissionAndEntitlement() throws Exception {
        String loginId=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO staff(owner_id,login_id,password_hash,display_name,created_at,updated_at) VALUES (?,?,'x','점원',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",owner,loginId);
        long staff=jdbc.queryForObject("SELECT id FROM staff WHERE login_id=?",Long.class,loginId);
        jdbc.update("INSERT INTO staff_assignment(staff_id,store_id,can_view_dashboard,can_correct_receipt,created_at,updated_at) VALUES (?,?,true,false,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",staff,store);
        AccountPrincipal member=sessions.start(staff,AccountRole.STAFF).principal();
        mvc.perform(get(path(store)).header("Authorization",auth(member))).andExpect(status().isOk());
        mvc.perform(get(path(otherStore)).header("Authorization",auth(member))).andExpect(status().isNotFound());
        jdbc.update("UPDATE staff_assignment SET can_view_dashboard=false WHERE staff_id=?",staff);
        mvc.perform(get(path(store)).header("Authorization",auth(member))).andExpect(status().isForbidden());
        jdbc.update("UPDATE staff_assignment SET can_view_dashboard=true,deleted_at=UTC_TIMESTAMP(6) WHERE staff_id=?",staff);
        mvc.perform(get(path(store)).header("Authorization",auth(member))).andExpect(status().isForbidden());
        jdbc.update("UPDATE staff_assignment SET deleted_at=null WHERE staff_id=?",staff);
        jdbc.update("UPDATE entitlement SET expires_at='2026-01-02' WHERE owner_id=?",owner);
        mvc.perform(get(path(store)).header("Authorization",auth(member))).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(get(path(store)).header("Authorization",auth(principal))).andExpect(status().isOk());
        String outsiderEmail = UUID.randomUUID() + "@example.test";
        jdbc.update("""
                INSERT INTO owner (id, email, signup_method, display_name, created_at, updated_at)
                VALUES (?, ?, 'GOOGLE', '다른 점주', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, OwnerFixture.nextId(jdbc), outsiderEmail);
        long outsiderId = jdbc.queryForObject("SELECT id FROM owner WHERE email = ?", Long.class, outsiderEmail);
        AccountPrincipal outsider = sessions.start(outsiderId, AccountRole.OWNER).principal();
        mvc.perform(get(path(store)).header("Authorization",auth(outsider))).andExpect(status().isNotFound());
    }
}
