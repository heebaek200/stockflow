package com.stockflow.stockflow.recommendation;

import com.stockflow.stockflow.account.OwnerFixture;


import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.inventory.repository.StockMovementRepository;
import com.stockflow.stockflow.recommendation.service.TurnoverService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.time.*;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.hibernate.stat.Statistics;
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
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** 실제 MySQL 이력, 응답 숫자 및 최신 점포 인가를 함께 검증한다. */
@SpringBootTest(properties={"spring.jpa.properties.hibernate.generate_statistics=true",
        "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=OFF"})
@AutoConfigureMockMvc
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named="RUN_FOUNDATION_INTEGRATION", matches="true")
class TurnoverApiIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired TurnoverService service;
    @Autowired StockMovementRepository movements;
    @Autowired EntityManagerFactory factory;
    @Autowired MutableClock clock;
    private long owner, store, otherStore, item;
    private AccountPrincipal principal;

    @org.springframework.boot.test.context.TestConfiguration
    static class ClockConfiguration {
        @org.springframework.context.annotation.Bean
        @org.springframework.context.annotation.Primary
        MutableClock turnoverTestClock() { return new MutableClock(); }
    }
    static class MutableClock extends Clock {
        final AtomicReference<Instant> now;
        final ZoneId zone;
        MutableClock() { this(new AtomicReference<>(Instant.parse("2026-12-03T15:00:00Z")), ZoneOffset.UTC); }
        MutableClock(AtomicReference<Instant> now, ZoneId zone) { this.now=now; this.zone=zone; }
        @Override public Instant instant() { return now.get(); }
        @Override public ZoneId getZone() { return zone; }
        @Override public Clock withZone(ZoneId zone) { return new MutableClock(now, zone); }
    }

    @BeforeEach void setup() {
        clock.now.set(Instant.parse("2026-12-03T15:00:00Z")); // 한국은 12월 4일이다.
        String email=UUID.randomUUID()+"@example.test";
        jdbc.update("INSERT INTO owner(id, email,signup_method,password_hash,display_name,created_at,updated_at) VALUES (?, ?,'EMAIL','x','회전율 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", OwnerFixture.nextId(jdbc),email);
        owner=jdbc.queryForObject("SELECT id FROM owner WHERE email=?",Long.class,email);
        store=createStore(); otherStore=createStore(); item=createItem(store,"RETAIL","2026-11-30 15:00:00");
        String key=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO payment(owner_id,provider_code,request_key,merchant_order_id,amount,status,requested_at,approved_at) VALUES (?,'KAKAOPAY',?,?,9900,'APPROVED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",owner,key,key);
        long payment=jdbc.queryForObject("SELECT id FROM payment WHERE request_key=?",Long.class,key);
        jdbc.update("INSERT INTO entitlement(owner_id,payment_id,acquired_at,starts_at,expires_at) VALUES (?,?,'2026-01-01','2026-01-01','2027-01-01')",owner,payment);
        principal=sessions.start(owner,AccountRole.OWNER).principal();
    }
    private long createStore() {
        String name=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO store(owner_id,name,created_at,updated_at) VALUES (?,?,'2026-01-01','2026-01-01')",owner,name);
        return jdbc.queryForObject("SELECT id FROM store WHERE name=?",Long.class,name);
    }
    private long createItem(long storeId,String kind,String createdAt) {
        String name=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO item(store_id,name,base_unit,item_kind,created_at,updated_at) VALUES (?,?,'EA',?,?,?)",storeId,name,kind,createdAt,createdAt);
        long id=jdbc.queryForObject("SELECT id FROM item WHERE store_id=? AND name=?",Long.class,storeId,name);
        jdbc.update("INSERT INTO stock_balance(store_id,item_id,quantity,version,created_at,updated_at) VALUES (?,?,0,0,?,?)",storeId,id,createdAt,createdAt);
        return id;
    }
    private long movement(long id,String date,String type,long delta,Long original) {
        long balance=jdbc.queryForObject("SELECT id FROM stock_balance WHERE item_id=?",Long.class,id);
        long before=jdbc.queryForObject("SELECT quantity FROM stock_balance WHERE id=?",Long.class,balance);
        jdbc.update("UPDATE stock_balance SET quantity=quantity+?,version=version+1 WHERE id=?",delta,balance);
        long version=jdbc.queryForObject("SELECT version FROM stock_balance WHERE id=?",Long.class,balance);
        jdbc.update("INSERT INTO stock_movement(stock_balance_id,balance_version,movement_type,quantity_before,quantity_delta,quantity_after,business_date,occurred_at,actor_type,actor_owner_id,revises_movement_id,reason) VALUES (?,?,?,?,?,?,?,?,'OWNER',?,?,'집계 검증')",
                balance,version,type,before,delta,before+delta,date,date+" 09:00:00",owner,original);
        return jdbc.queryForObject("SELECT id FROM stock_movement WHERE stock_balance_id=? AND balance_version=?",Long.class,balance,version);
    }
    private String auth(AccountPrincipal user) { return "Bearer "+tokens.issue(user).accessToken(); }
    private String base(long storeId,long id) { return "/api/stores/"+storeId+"/items/"+id; }
    private ResultActions turnover(AccountPrincipal user,long storeId,long id,String from,String to) throws Exception {
        return mvc.perform(get(base(storeId,id)+"/turnover").param("fromDate",from).param("toDate",to).header("Authorization",auth(user)));
    }
    private JsonNode read(long id,String from,String to) throws Exception {
        return json.readTree(turnover(principal,store,id,from,to).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()).get("data");
    }
    private ResultActions save(AccountPrincipal user,long id,String body) throws Exception {
        return mvc.perform(put(base(store,id)+"/turnover-settings").header("Authorization",auth(user)).contentType(MediaType.APPLICATION_JSON).content(body));
    }
    private void custom(long id,String formula) throws Exception {
        save(principal,id,"{\"templateCode\":\"CUSTOM\",\"customFormula\":\""+formula+"\"}").andExpect(status().isOk());
    }
    private void sample() {
        movement(item,"2026-12-01","INITIAL_STOCK",14,null);
        movement(item,"2026-12-01","SALE",-10,null);
        movement(item,"2026-12-03","OTHER_ISSUE",-2,null);
    }

    private void compareOpeningQuantity(long balance, long version, LocalDate fromDate, String expected) {
        try (EntityManager entityManager=factory.createEntityManager()) {
            Object nativeResult=entityManager.createNativeQuery("""
                    SELECT COALESCE(SUM(quantity_delta), 0) FROM stock_movement
                    WHERE stock_balance_id = :balanceId AND balance_version <= :version
                      AND business_date < :fromDate
                    """).setParameter("balanceId",balance).setParameter("version",version)
                    .setParameter("fromDate",fromDate).getSingleResult();
            Object hqlResult=entityManager.createQuery("""
                    SELECT COALESCE(SUM(CAST(m.quantityDelta AS BigDecimal)), 0)
                    FROM StockMovement m
                    WHERE m.stockBalance.id = :balanceId AND m.balanceVersion <= :version
                      AND m.businessDate < :fromDate
                    """,BigDecimal.class).setParameter("balanceId",balance).setParameter("version",version)
                    .setParameter("fromDate",fromDate).getSingleResult();
            assertThat(nativeResult).isExactlyInstanceOf(BigDecimal.class);
            assertThat(hqlResult).isExactlyInstanceOf(BigDecimal.class);
            assertThat((BigDecimal) nativeResult).isEqualByComparingTo(expected);
            assertThat((BigDecimal) hqlResult).isEqualByComparingTo(expected);
            BigDecimal repositoryResult=movements.sumTurnoverOpeningQuantity(balance,version,fromDate);
            assertThat(repositoryResult).isExactlyInstanceOf(BigDecimal.class).isEqualByComparingTo(expected);
            System.out.printf("기초 재고 비교: 기대값=%s, Native=%s (%s), HQL=%s (%s), Repository=%s (%s)%n",
                    expected,nativeResult,nativeResult.getClass().getName(),hqlResult,hqlResult.getClass().getName(),
                    repositoryResult,repositoryResult.getClass().getName());
        }
    }

    @Test void 기초재고합계의Native와Hql반환타입및일반값이같다() {
        movement(item,"2026-12-01","INITIAL_STOCK",10,null);
        movement(item,"2026-12-01","SALE",-2,null);
        movement(item,"2026-12-01","RECEIPT",5,null);
        movement(item,"2026-12-02","SALE",-1,null);
        long balance=jdbc.queryForObject("SELECT id FROM stock_balance WHERE item_id=?",Long.class,item);
        compareOpeningQuantity(balance,4,LocalDate.of(2026,12,2),"13");
        compareOpeningQuantity(balance,2,LocalDate.of(2026,12,2),"8");
    }

    @Test void 기초재고합계의Native와Hql은빈결과를BigDecimal영으로반환한다() {
        long balance=jdbc.queryForObject("SELECT id FROM stock_balance WHERE item_id=?",Long.class,item);
        compareOpeningQuantity(balance,0,LocalDate.of(2026,12,2),"0");
    }

    @Test void 기초재고합계의Native와Hql은Long범위초과합계도정확하다() {
        // 기록 순서의 현재고는 항상 Long 범위지만, 소급 업무일 기준 합계는 Long 범위를 넘는다.
        movement(item,"2026-12-01","INITIAL_STOCK",Long.MAX_VALUE,null);
        movement(item,"2026-12-03","SALE",-Long.MAX_VALUE,null);
        movement(item,"2026-12-01","RECEIPT",Long.MAX_VALUE,null);
        long balance=jdbc.queryForObject("SELECT id FROM stock_balance WHERE item_id=?",Long.class,item);
        compareOpeningQuantity(balance,3,LocalDate.of(2026,12,2),"18446744073709551614");
        compareOpeningQuantity(balance,1,LocalDate.of(2026,12,2),"9223372036854775807");
    }

    private void backdatedReceipt() throws Exception {
        clock.now.set(Instant.parse("2026-12-01T00:00:00Z"));
        mvc.perform(post(base(store,item)+"/initial-stock").header("Authorization",auth(principal))
                .contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":10}"))
                .andExpect(status().isCreated());
        clock.now.set(Instant.parse("2026-12-03T00:00:00Z"));
        mvc.perform(post("/api/stores/"+store+"/sales").header("Authorization",auth(principal))
                .contentType(MediaType.APPLICATION_JSON).content("{\"itemId\":"+item+",\"quantity\":2,\"amount\":0}"))
                .andExpect(status().isCreated());
        clock.now.set(Instant.parse("2026-12-03T15:00:00Z"));
        // UTC는 12월 1일이지만 한국 업무일은 12월 2일인 입고를 나중에 기록한다.
        mvc.perform(post("/api/stores/"+store+"/receipts").header("Authorization",auth(principal))
                .contentType(MediaType.APPLICATION_JSON).content("{\"receivedAt\":\"2026-12-01T15:30:00Z\",\"items\":[{\"itemId\":"+item+",\"quantity\":5}]}"))
                .andExpect(status().isCreated());
    }

    @Test void 소급입고후업무일별증감으로기간마감재고를복원한다() throws Exception {
        backdatedReceipt();
        JsonNode data=read(item,"2026-12-02","2026-12-03");
        assertThat(data.get("averageClosingStock").decimalValue()).isEqualByComparingTo("14");
        assertThat(data.get("netSales").longValue()).isEqualTo(2);
        assertThat(data.get("turnover").decimalValue()).isEqualByComparingTo("0.1429");
        assertThat(read(item,"2026-12-02","2026-12-02").get("averageClosingStock").decimalValue()).isEqualByComparingTo("15");
        assertThat(read(item,"2026-12-02","2026-12-04").get("averageClosingStock").decimalValue()).isEqualByComparingTo("13.6667");
    }

    @Test void 소급입고후시작일이전증감전체로기초재고를계산한다() throws Exception {
        backdatedReceipt();
        JsonNode data=read(item,"2026-12-03","2026-12-03");
        assertThat(data.get("averageClosingStock").decimalValue()).isEqualByComparingTo("13");
        assertThat(data.get("netSales").longValue()).isEqualTo(2);
        assertThat(data.get("turnover").decimalValue()).isEqualByComparingTo("0.1538");
    }

    @Test void 정확한평균과영분모와정상영을반환한다() throws Exception {
        sample();
        JsonNode data=read(item,"2026-12-01","2026-12-03");
        assertThat(data.get("averageClosingStock").decimalValue()).isEqualByComparingTo("3.3333");
        assertThat(data.get("turnover").decimalValue()).isEqualByComparingTo("3");
        assertThat(data.get("numerator").longValue()).isEqualTo(10);
        assertThat(data.get("netSales").longValue()).isEqualTo(10);
        assertThat(data.get("consumptionIssues").longValue()).isZero();
        custom(item,"1 / (AVERAGE_CLOSING_STOCK * 3 - 10)");
        assertThat(read(item,"2026-12-01","2026-12-03").get("turnover").isNull()).isTrue();
        custom(item,"NET_SALES - 10");
        JsonNode zero=read(item,"2026-12-01","2026-12-03").get("turnover");
        assertThat(zero.isNumber()).isTrue(); assertThat(zero.asString()).isEqualTo("0");
        assertThat(read(item,"2026-12-01","2026-12-03").get("numerator").isNull()).isTrue();
    }
    @Test void 등록일이전과무변동일및오늘현재고를적용한다() throws Exception {
        sample();
        assertThat(read(item,"2026-11-01","2026-12-03").get("averageClosingStock").decimalValue()).isEqualByComparingTo("3.3333");
        JsonNode before=read(item,"2026-11-01","2026-11-30");
        assertThat(before.get("averageClosingStock").isNull()).isTrue();
        assertThat(before.get("turnover").isNull()).isTrue();
        assertThat(read(item,"2026-12-02","2026-12-02").get("averageClosingStock").decimalValue()).isEqualByComparingTo("4");
        movement(item,"2026-12-04","RECEIPT",6,null);
        assertThat(read(item,"2026-12-04","2026-12-04").get("averageClosingStock").decimalValue()).isEqualByComparingTo("8");
        assertThat(read(item,"2026-12-01","2026-12-04").get("averageClosingStock").decimalValue()).isEqualByComparingTo("4.5");
        assertThat(read(item,"2026-12-01","2026-12-03").get("averageClosingStock").decimalValue()).isEqualByComparingTo("3.3333");
    }
    @Test void 영재고와이력없는등록품목을처리한다() throws Exception {
        JsonNode empty=read(item,"2026-12-01","2026-12-03");
        assertThat(empty.get("averageClosingStock").decimalValue()).isEqualByComparingTo("0");
        assertThat(empty.get("turnover").isNull()).isTrue();
        custom(item,"7");
        assertThat(read(item,"2026-12-01","2026-12-03").get("turnover").isNull()).isTrue();
        movement(item,"2026-12-01","INITIAL_STOCK",4,null);
        custom(item,"1 / 0");
        assertThat(read(item,"2026-12-01","2026-12-03").get("turnover").isNull()).isTrue();
    }
    @Test void 원재료소비및판매의정정취소증감을각처리일에집계한다() throws Exception {
        long raw=createItem(store,"INGREDIENT","2026-11-30 15:00:00");
        movement(raw,"2026-12-01","INITIAL_STOCK",100,null);
        long consumption=movement(raw,"2026-12-01","CONSUMPTION_ISSUE",-10,null);
        movement(raw,"2026-12-02","CORRECTION",-2,consumption);
        movement(raw,"2026-12-03","CANCELLATION",12,consumption);
        movement(raw,"2026-12-03","OTHER_ISSUE",-3,null);
        JsonNode result=read(raw,"2026-12-01","2026-12-02");
        assertThat(result.get("consumptionIssues").longValue()).isEqualTo(12);
        assertThat(result.get("numerator").longValue()).isEqualTo(12);
        assertThat(result.get("netSales").longValue()).isZero();
        assertThat(read(raw,"2026-12-03","2026-12-03").get("consumptionIssues").longValue()).isEqualTo(-12);
        assertThat(read(raw,"2026-12-01","2026-12-03").get("turnover").decimalValue()).isZero();
        movement(item,"2026-12-01","INITIAL_STOCK",20,null);
        long sale=movement(item,"2026-12-01","SALE",-10,null);
        movement(item,"2026-12-02","CORRECTION",3,sale);
        movement(item,"2026-12-03","CANCELLATION",7,sale);
        assertThat(read(item,"2026-12-02","2026-12-03").get("netSales").longValue()).isEqualTo(-10);
        assertThat(read(item,"2026-12-01","2026-12-03").get("turnover").decimalValue()).isZero();
    }
    @Test void 날짜와수식입력오류는해당필드로반환하고설정을보존한다() throws Exception {
        turnover(principal,store,item,"2026-12-01","2026-12-05").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("toDate"))
                .andExpect(jsonPath("$.errors[0].code").value("OUT_OF_RANGE"));
        custom(item,"-(NET_SALES + 2) / +0.5");
        for (String formula : new String[]{".5","1.","1e2","foo","NET_SALES(1)","(1","1;2",""}) {
            save(principal,item,"{\"templateCode\":\"CUSTOM\",\"customFormula\":\""+formula+"\"}")
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.errors[0].field").value("customFormula"));
        }
        mvc.perform(get(base(store,item)+"/turnover-settings").header("Authorization",auth(principal)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.customFormula").value("-(NET_SALES + 2) / +0.5"));
        turnover(principal,store,item,"2026-12-03","2026-12-01").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("fromDate"));
        turnover(principal,store,item,"2026-02-30","2026-12-03").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].code").value("INVALID_FORMAT"));
        mvc.perform(get(base(store,item)+"/turnover").header("Authorization",auth(principal)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].code").value("REQUIRED"));
    }
    @Test void 기본설정조회는저장하지않고저장은기존한행만수정한다() throws Exception {
        sample();
        long before=jdbc.queryForObject("SELECT COUNT(*) FROM stock_movement",Long.class);
        mvc.perform(get(base(store,item)+"/turnover-settings").header("Authorization",auth(principal)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.templateCode").value("NET_SALES"))
                .andExpect(jsonPath("$.data.customFormula").isEmpty());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM turnover_setting WHERE item_id=?",Long.class,item)).isZero();
        custom(item,"1 / 0.00001");
        assertThat(read(item,"2026-12-01","2026-12-03").get("turnover").decimalValue()).isEqualByComparingTo("100000");
        long setting=jdbc.queryForObject("SELECT id FROM turnover_setting WHERE item_id=?",Long.class,item);
        save(principal,item,"{\"templateCode\":\"CONSUMPTION_ISSUES\",\"customFormula\":null}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.customFormula").isEmpty());
        assertThat(jdbc.queryForObject("SELECT id FROM turnover_setting WHERE item_id=?",Long.class,item)).isEqualTo(setting);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM turnover_setting WHERE item_id=?",Long.class,item)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stock_movement",Long.class)).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT quantity FROM stock_balance WHERE item_id=?",Long.class,item)).isEqualTo(2);
        long raw=createItem(store,"INGREDIENT","2026-11-30 15:00:00");
        mvc.perform(get(base(store,raw)+"/turnover-settings").header("Authorization",auth(principal)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.templateCode").value("CONSUMPTION_ISSUES"));
    }
    @Test void 점포를격리하고조회쿼리수가기간과무관하다() throws Exception {
        sample();
        long other=createItem(otherStore,"RETAIL","2026-01-01 00:00:00");
        movement(other,"2026-12-01","INITIAL_STOCK",100,null);
        movement(other,"2026-12-01","SALE",-50,null);
        turnover(principal,store,other,"2026-12-01","2026-12-03").andExpect(status().isNotFound());
        mvc.perform(get(base(store,other)+"/turnover-settings").header("Authorization",auth(principal))).andExpect(status().isNotFound());
        Statistics stats=factory.unwrap(SessionFactory.class).getStatistics();
        stats.clear(); service.get(principal,store,item,"2026-12-01","2026-12-03"); long count=stats.getPrepareStatementCount();
        stats.clear(); service.get(principal,store,item,"2020-01-01","2026-12-03");
        assertThat(stats.getPrepareStatementCount()).isEqualTo(count);
        assertThat(count).isLessThanOrEqualTo(6);
        assertThat(read(item,"2026-12-01","2026-12-03").get("netSales").longValue()).isEqualTo(10);
    }
    @Test void 소유점주는만료후조회만가능하고점원은설정을변경할수없다() throws Exception {
        sample();
        String login=UUID.randomUUID().toString();
        jdbc.update("INSERT INTO staff(owner_id,login_id,password_hash,display_name,created_at,updated_at) VALUES (?,?,'x','분석 점원',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",owner,login);
        long staff=jdbc.queryForObject("SELECT id FROM staff WHERE login_id=?",Long.class,login);
        jdbc.update("INSERT INTO staff_assignment(staff_id,store_id,can_view_dashboard,can_correct_receipt,created_at,updated_at) VALUES (?,?,true,false,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",staff,store);
        AccountPrincipal member=sessions.start(staff,AccountRole.STAFF).principal();
        turnover(member,store,item,"2026-12-01","2026-12-03").andExpect(status().isOk());
        save(member,item,"{\"templateCode\":\"NET_SALES\",\"customFormula\":null}").andExpect(status().isForbidden());
        mvc.perform(get(base(store,item)+"/turnover-settings").header("Authorization",auth(member))).andExpect(status().isForbidden());
        jdbc.update("UPDATE staff_assignment SET can_view_dashboard=false WHERE staff_id=?",staff);
        turnover(member,store,item,"2026-12-01","2026-12-03").andExpect(status().isForbidden());
        jdbc.update("UPDATE staff_assignment SET can_view_dashboard=true WHERE staff_id=?",staff);
        jdbc.update("UPDATE entitlement SET expires_at='2026-12-03 15:00:00' WHERE owner_id=?",owner);
        turnover(member,store,item,"2026-12-01","2026-12-03").andExpect(status().isForbidden());
        turnover(principal,store,item,"2026-12-01","2026-12-03").andExpect(status().isOk());
        mvc.perform(get(base(store,item)+"/turnover-settings").header("Authorization",auth(principal)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.templateCode").value("NET_SALES"));
        save(principal,item,"{\"templateCode\":\"NET_SALES\",\"customFormula\":null}")
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
    }
}
