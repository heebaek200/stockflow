package com.stockflow.stockflow.ordering;

import com.stockflow.stockflow.account.OwnerFixture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.stockflow.stockflow.account.security.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class PurchaseApiIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired ObjectMapper json;

    @Test
    void managesOrdersWithoutStockChangesAndPreservesDeletedReferences() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        jdbc.update("INSERT INTO owner(id, email,signup_method,password_hash,display_name,created_at,updated_at) VALUES (?, ?,'EMAIL','x','점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", OwnerFixture.nextId(jdbc), email);
        long owner = jdbc.queryForObject("SELECT id FROM owner WHERE email=?", Long.class, email);
        jdbc.update("INSERT INTO store(owner_id,name,created_at,updated_at) VALUES (?,'점포',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", owner);
        long store = jdbc.queryForObject("SELECT id FROM store WHERE owner_id=?", Long.class, owner);
        String key = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO payment(owner_id,provider_code,request_key,merchant_order_id,amount,status,requested_at,approved_at) VALUES (?,'KAKAOPAY',?,?,10000,'APPROVED',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", owner,key,key);
        long payment = jdbc.queryForObject("SELECT id FROM payment WHERE request_key=?", Long.class, key);
        jdbc.update("INSERT INTO entitlement(owner_id,payment_id,acquired_at,starts_at,expires_at) VALUES (?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6)-INTERVAL 1 DAY,UTC_TIMESTAMP(6)+INTERVAL 1 DAY)", owner,payment);
        String auth = "Bearer " + tokens.issue(sessions.start(owner, AccountRole.OWNER).principal()).accessToken();
        long supplier = id(mvc.perform(post("/api/suppliers").header("Authorization",auth).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"거래처\",\"contact\":null}")).andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray());
        String itemJson = "{\"name\":\"원두\",\"baseUnit\":\"G\",\"itemKind\":\"INGREDIENT\",\"defaultSaleUnitPrice\":null,\"shortageThreshold\":10,\"overstockThreshold\":30}";
        long first = id(mvc.perform(post("/api/stores/{id}/items",store).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(itemJson)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray());
        long second = id(mvc.perform(post("/api/stores/{id}/items",store).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(itemJson.replace("원두","우유"))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray());
        String path = "/api/stores/"+store+"/orders";
        String body = "{\"supplierId\":%d,\"orderedOn\":\"2026-12-08\",\"items\":[{\"itemId\":%d,\"quantity\":3},{\"itemId\":%d,\"quantity\":2}]}".formatted(supplier,first,second);
        long order = id(mvc.perform(post(path).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andExpect(jsonPath("$.data.items.length()").value(2)).andReturn().getResponse().getContentAsByteArray());
        mvc.perform(put("/api/suppliers/{id}",supplier).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"수정 거래처\",\"contact\":\"010\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/suppliers/{id}",supplier).header("Authorization",auth)).andExpect(status().isOk()).andExpect(jsonPath("$.data.name").value("수정 거래처"));
        mvc.perform(get("/api/suppliers").header("Authorization",auth).param("page","21474837")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("page"));
        mvc.perform(post("/api/suppliers").header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"거래처\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("contact"));
        mvc.perform(post(path).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(body.replace("\"quantity\":2", "\"quantity\":2.5")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(post(path).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(body.replace("2026-12-08", "2026-1-8")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(post("/api/suppliers").header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content("[]"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mvc.perform(get(path).header("Authorization",auth).param("fromDate","2026-12-10").param("toDate","2026-12-01")).andExpect(status().isBadRequest());
        mvc.perform(post(path).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(body.replace("\"quantity\":2", "\"quantity\":0"))).andExpect(status().isBadRequest());
        mvc.perform(put(path+"/{id}",order).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(body.replace("\"quantity\":2", "\"quantity\":0"))).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order WHERE store_id=?", Long.class,store)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT SUM(quantity) FROM purchase_order_line WHERE purchase_order_id=?", Long.class,order)).isEqualTo(5);
        // CI의 DB 범위 권한으로도 상세 저장 중 실패를 발생시킬 수 있도록 CHECK를 사용한다.
        jdbc.execute("ALTER TABLE purchase_order_line ADD CONSTRAINT purchase_test_failure CHECK (quantity <> 999)");
        try {
            mvc.perform(post(path).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON)
                    .content(body.replace("\"quantity\":2", "\"quantity\":999"))).andExpect(status().isInternalServerError());
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order WHERE store_id=?",Long.class,store)).isEqualTo(1);
            mvc.perform(put(path+"/{id}",order).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON)
                    .content(body.replace("\"quantity\":2", "\"quantity\":999").replace("2026-12-08", "2026-12-10"))).andExpect(status().isInternalServerError());
            assertThat(jdbc.queryForObject("SELECT SUM(quantity) FROM purchase_order_line WHERE purchase_order_id=?",Long.class,order)).isEqualTo(5);
            assertThat(jdbc.queryForObject("SELECT ordered_on FROM purchase_order WHERE id=?",java.time.LocalDate.class,order)).isEqualTo(java.time.LocalDate.of(2026,12,8));
        } finally { jdbc.execute("ALTER TABLE purchase_order_line DROP CHECK purchase_test_failure"); }
        String otherEmail = UUID.randomUUID()+"@example.test";
        jdbc.update("INSERT INTO owner(id, email,signup_method,password_hash,display_name,created_at,updated_at) VALUES (?, ?,'EMAIL','x','다른 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))", OwnerFixture.nextId(jdbc), otherEmail);
        long otherOwner = jdbc.queryForObject("SELECT id FROM owner WHERE email=?", Long.class,otherEmail);
        jdbc.update("INSERT INTO supplier(owner_id,name,created_at,updated_at) VALUES (?,'외부 거래처',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",otherOwner);
        long otherSupplier = jdbc.queryForObject("SELECT id FROM supplier WHERE owner_id=?",Long.class,otherOwner);
        mvc.perform(post(path).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(body.replace("\"supplierId\":"+supplier,"\"supplierId\":"+otherSupplier))).andExpect(status().isNotFound());
        jdbc.update("INSERT INTO store(owner_id,name,created_at,updated_at) VALUES (?,'다른 점포',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",owner);
        long otherStore = jdbc.queryForObject("SELECT MAX(id) FROM store WHERE owner_id=?",Long.class,owner);
        long otherItem = id(mvc.perform(post("/api/stores/{id}/items",otherStore).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(itemJson)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray());
        mvc.perform(post(path).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(body.replace("\"itemId\":"+second,"\"itemId\":"+otherItem))).andExpect(status().isNotFound());
        mvc.perform(post(path).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(body.replace("\"itemId\":"+second,"\"itemId\":"+first))).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchase_order WHERE store_id=?",Long.class,store)).isEqualTo(1);
        String staffId = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO staff(owner_id,login_id,password_hash,display_name,created_at,updated_at) VALUES (?,?,'x','점원',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",owner,staffId);
        long staff = jdbc.queryForObject("SELECT id FROM staff WHERE login_id=?",Long.class,staffId);
        jdbc.update("INSERT INTO staff_assignment(staff_id,store_id,created_at,updated_at) VALUES (?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",staff,store);
        String staffAuth = "Bearer " + tokens.issue(sessions.start(staff, AccountRole.STAFF).principal()).accessToken();
        mvc.perform(get(path).header("Authorization",staffAuth)).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(get("/api/suppliers").header("Authorization",staffAuth)).andExpect(status().isForbidden());
        mvc.perform(delete("/api/stores/{store}/items/{item}",store,second).header("Authorization",auth)).andExpect(status().isNoContent());
        mvc.perform(put(path+"/{id}",order).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        mvc.perform(post(path).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        mvc.perform(put(path+"/{id}",order).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(body.replace("2026-12-08","2026-12-09"))).andExpect(status().isOk());
        long earlier = id(mvc.perform(post(path).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON)
                .content(body.replace("2026-12-08","2026-12-09").replace(",{\"itemId\":"+second+",\"quantity\":2}", ""))).andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray());
        mvc.perform(get(path).header("Authorization",auth).param("page","0").param("size","1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].id").value(earlier)).andExpect(jsonPath("$.data.totalElements").value(2));
        mvc.perform(get(path).header("Authorization",auth).param("page","1").param("size","1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].id").value(order));
        mvc.perform(get(path).header("Authorization",auth).param("fromDate","2026-12-09").param("toDate","2026-12-09"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(2));
        mvc.perform(delete(path+"/{id}",earlier).header("Authorization",auth)).andExpect(status().isNoContent());
        mvc.perform(get(path).param("itemId",Long.toString(first)).header("Authorization",auth)).andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
        mvc.perform(delete("/api/suppliers/{id}",supplier).header("Authorization",auth)).andExpect(status().isNoContent());
        mvc.perform(get(path+"/{id}",order).header("Authorization",auth)).andExpect(status().isOk()).andExpect(jsonPath("$.data.supplierName").value("수정 거래처")).andExpect(jsonPath("$.data.items[1].itemName").value("우유"));
        mvc.perform(post(path).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        mvc.perform(put(path+"/{id}",order).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT SUM(quantity) FROM stock_balance WHERE store_id=?", Long.class,store)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM stock_receipt WHERE store_id=?", Long.class,store)).isZero();
        jdbc.update("UPDATE entitlement SET expires_at=UTC_TIMESTAMP(6)-INTERVAL 1 SECOND WHERE owner_id=?",owner);
        mvc.perform(get("/api/suppliers").header("Authorization",auth)).andExpect(status().isOk());
        mvc.perform(get(path+"/{id}",order).header("Authorization",auth)).andExpect(status().isOk());
        mvc.perform(post("/api/suppliers").header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"만료\",\"contact\":null}")).andExpect(status().isForbidden());
        mvc.perform(delete(path+"/{id}",order).header("Authorization",auth)).andExpect(status().isForbidden());
        mvc.perform(post(path).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(get(path).header("Authorization",auth)).andExpect(status().isOk());
        mvc.perform(put(path+"/{id}",order).header("Authorization",auth).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ENTITLEMENT_REQUIRED"));
        jdbc.update("UPDATE entitlement SET expires_at=UTC_TIMESTAMP(6)+INTERVAL 1 DAY WHERE owner_id=?",owner);
        mvc.perform(delete(path+"/{id}",order).header("Authorization",auth)).andExpect(status().isNoContent());
        mvc.perform(get(path+"/{id}",order).header("Authorization",auth)).andExpect(status().isNotFound());
    }
    private long id(byte[] response) { return json.readTree(response).get("data").get("id").asLong(); }
}
