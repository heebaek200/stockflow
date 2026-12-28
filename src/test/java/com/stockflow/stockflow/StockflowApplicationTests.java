package com.stockflow.stockflow;


import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockflow.stockflow.account.dto.TokenResponse;
import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow.account.service.TestMailbox;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.account.security.AccessTokens;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.util.UUID;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = "stockflow.auth.access-token-ttl=12h")
@AutoConfigureMockMvc
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class StockflowApplicationTests {
    private static final String PASSWORD = "valid-password-123";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired TestMailbox mailbox;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;
    @Autowired LoginSessions sessions;
    @Autowired StringRedisTemplate redis;
    @Autowired AccessTokens tokens;
    @Autowired AuthSettings authSettings;
    @Autowired Clock clock;

    @Test
    void confirmedOwnerSignsUpOnceAndCanLogInAndRefresh() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        JsonNode challenge = data(postJson("/api/auth/owners/email-verifications", """
                {"email":"%s"}
                """.formatted(email)).andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value(202)));
        postJson("/api/auth/owners/email-verifications", json.writeValueAsString(java.util.Map.of("email", email)))
                .andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
        String confirmPath = "/api/auth/owners/email-verifications/" + challenge.get("verificationId").asString() + "/confirm";
        String confirm = "{\"code\":\"" + mailbox.takeCode(email).orElseThrow() + "\"}";
        String proof = data(postJson(confirmPath, confirm).andExpect(status().isOk())).get("verificationToken").asString();
        postJson(confirmPath, confirm).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_VERIFICATION_INVALID"));
        String signup = """
                {"email":"%s","displayName":"점주","password":"%s","verificationToken":"%s"}
                """.formatted(email, PASSWORD, proof);
        long ownerId = data(postJson("/api/auth/owners/signup", signup)
                .andExpect(status().isCreated())).get("accountId").asLong();
        postJson("/api/auth/owners/signup", signup).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_VERIFICATION_INVALID"));
        String hash = jdbc.queryForObject("SELECT password_hash FROM owner WHERE id = ?", String.class, ownerId);
        assertThat(hash).isNotEqualTo(PASSWORD);
        assertThat(passwords.matches(PASSWORD, hash)).isTrue();

        ResultActions login = postJson("/api/auth/owners/login", """
                {"email":"%s","password":"%s"}
                """.formatted(email, PASSWORD)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.expiresIn").value(900));
        String token = data(login).get("accessToken").asString();
        String localToken = localTokens().issue(tokens.parse(token)).accessToken();
        Cookie cookie = login.andReturn().getResponse().getCookie("stockflow_refresh");
        assertThat(cookie).isNotNull();
        assertThat(cookie.isHttpOnly() && cookie.getSecure()).isTrue();
        assertThat(cookie.getPath()).isEqualTo("/api/auth");
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Strict");
        assertThat(cookie.getMaxAge()).isEqualTo(604800);
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.ownerContext.entitlementState").value("NOT_PURCHASED"));

        mvc.perform(post("/api/auth/refresh").header(HttpHeaders.ORIGIN, "https://other.example").cookie(cookie))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(post("/api/auth/refresh").cookie(cookie)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403)).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        String origin = System.getenv("APP_ORIGIN");
        Cookie rotated = mvc.perform(post("/api/auth/refresh").header(HttpHeaders.ORIGIN, origin).cookie(cookie))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.expiresIn").value(900))
                .andReturn().getResponse().getCookie("stockflow_refresh");
        assertThat(rotated).isNotNull();
        assertThat(rotated.getMaxAge()).isEqualTo(604800);
        mvc.perform(post("/api/auth/refresh").header(HttpHeaders.ORIGIN, origin).cookie(cookie))
                .andExpect(status().isUnauthorized()).andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        Cookie deleted = mvc.perform(post("/api/auth/logout").header(HttpHeaders.ORIGIN, origin).cookie(rotated))
                .andExpect(status().isNoContent()).andReturn().getResponse().getCookie("stockflow_refresh");
        assertThat(deleted).isNotNull();
        assertThat(deleted.getMaxAge()).isZero();
        assertThat(deleted.isHttpOnly() && deleted.getSecure()).isTrue();
        assertThat(deleted.getPath()).isEqualTo("/api/auth");
        assertThat(deleted.getAttribute("SameSite")).isEqualTo("Strict");
        mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
        assertThat(tokens.parse(localToken).accountId()).isEqualTo(ownerId);
        mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + localToken))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(post("/api/auth/refresh").header(HttpHeaders.ORIGIN, origin).cookie(rotated))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    @Test
    void ownerCanCreateFirstStoreWithoutAnEntitlement() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        jdbc.update("""
                INSERT INTO owner (email, signup_method, password_hash, display_name, created_at, updated_at)
                VALUES (?, 'EMAIL', 'test-hash', '매장 생성 점주', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, email);
        long ownerId = jdbc.queryForObject("SELECT id FROM owner WHERE email = ?", Long.class, email);
        String token = tokens.issue(sessions.start(ownerId, AccountRole.OWNER).principal()).accessToken();

        mvc.perform(post("/api/stores")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("name"));

        ResultActions response = mvc.perform(post("/api/stores")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"첫 매장","areaCode":"seoul-gangnam","salesBand":"MEDIUM","sizeBand":"SMALL"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.code").value("SUCCESS"))
                .andExpect(jsonPath("$.data.id").isNumber())
                .andExpect(jsonPath("$.data.name").value("첫 매장"))
                .andExpect(jsonPath("$.data.areaCode").value("seoul-gangnam"))
                .andExpect(jsonPath("$.data.salesBand").value("MEDIUM"))
                .andExpect(jsonPath("$.data.sizeBand").value("SMALL"))
                .andExpect(jsonPath("$.errors").isEmpty());

        long storeId = data(response).get("id").asLong();
        assertThat(jdbc.queryForObject("SELECT owner_id FROM store WHERE id = ?", Long.class, storeId))
                .isEqualTo(ownerId);
        ResultActions secondResponse = mvc.perform(post("/api/stores")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"두 번째 매장\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("두 번째 매장"))
                .andExpect(jsonPath("$.data.areaCode").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.salesBand").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.data.sizeBand").value(org.hamcrest.Matchers.nullValue()));
        long secondStoreId = data(secondResponse).get("id").asLong();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM store WHERE owner_id = ?", Integer.class, ownerId))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM entitlement WHERE owner_id = ?", Integer.class, ownerId))
                .isZero();
        mvc.perform(get("/api/stores/" + storeId).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("첫 매장"))
                .andExpect(jsonPath("$.data.areaCode").value("seoul-gangnam"));
        mvc.perform(get("/api/stores/" + secondStoreId).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("두 번째 매장"))
                .andExpect(jsonPath("$.data.areaCode").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void storeListDetailsAndUpdatesStayWithinOwnerScope() throws Exception {
        String ownerEmail = UUID.randomUUID() + "@example.test";
        String otherOwnerEmail = UUID.randomUUID() + "@example.test";
        jdbc.update("""
                INSERT INTO owner (email, signup_method, password_hash, display_name, created_at, updated_at)
                VALUES (?, 'EMAIL', 'test-hash', '점포 소유 점주', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)),
                       (?, 'EMAIL', 'test-hash', '다른 점주', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, ownerEmail, otherOwnerEmail);
        long ownerId = jdbc.queryForObject("SELECT id FROM owner WHERE email = ?", Long.class, ownerEmail);
        long otherOwnerId = jdbc.queryForObject("SELECT id FROM owner WHERE email = ?", Long.class, otherOwnerEmail);
        String ownerToken = tokens.issue(sessions.start(ownerId, AccountRole.OWNER).principal()).accessToken();
        String otherOwnerToken = tokens.issue(sessions.start(otherOwnerId, AccountRole.OWNER).principal()).accessToken();
        long firstStoreId = data(postJson("/api/stores", """
                {"name":"매장 A","areaCode":"area-a","salesBand":"LOW","sizeBand":"SMALL"}
                """, ownerToken).andExpect(status().isCreated())).get("id").asLong();
        long secondStoreId = data(postJson("/api/stores", """
                {"name":"매장 B","areaCode":"area-b","salesBand":"HIGH","sizeBand":"LARGE"}
                """, ownerToken).andExpect(status().isCreated())).get("id").asLong();

        // 점주 ID를 점원으로 가장하지 않고 실제 계정·배정으로 역할 제한을 확인한다.
        String staffLoginId = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO staff (owner_id, login_id, password_hash, display_name, created_at, updated_at)
                VALUES (?, ?, ?, '점포 권한 검증 점원', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, ownerId, staffLoginId, passwords.encode(PASSWORD));
        long staffId = jdbc.queryForObject("SELECT id FROM staff WHERE login_id = ?", Long.class, staffLoginId);
        jdbc.update("""
                INSERT INTO staff_assignment
                  (staff_id, store_id, can_view_dashboard, can_correct_receipt, created_at, updated_at)
                VALUES (?, ?, FALSE, FALSE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, staffId, firstStoreId);
        String staffToken = tokens.issue(sessions.start(staffId, AccountRole.STAFF).principal()).accessToken();

        mvc.perform(post("/api/stores")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + staffToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"점원 요청 매장\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mvc.perform(get("/api/stores?page=0&size=1").header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].id").value(secondStoreId))
                .andExpect(jsonPath("$.data.items[0].deletable").value(true))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(1))
                .andExpect(jsonPath("$.data.totalElements").value(2));
        mvc.perform(get("/api/stores?page=0&size=101")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("size"));
        mvc.perform(get("/api/stores?page=21474836&size=100")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0))
                .andExpect(jsonPath("$.data.page").value(21474836))
                .andExpect(jsonPath("$.data.size").value(100));
        mvc.perform(get("/api/stores?page=21474837&size=100")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("page"));

        mvc.perform(get("/api/stores/" + firstStoreId).header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("매장 A"));
        mvc.perform(put("/api/stores/" + firstStoreId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"매장 A 수정","areaCode":"area-a2","salesBand":"MEDIUM","sizeBand":"MEDIUM"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("매장 A 수정"))
                .andExpect(jsonPath("$.data.areaCode").value("area-a2"));

        mvc.perform(get("/api/stores/" + firstStoreId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + otherOwnerToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        mvc.perform(put("/api/stores/" + firstStoreId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + otherOwnerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"타 점주 변경\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        mvc.perform(get("/api/stores/" + firstStoreId).header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("매장 A 수정"));
        mvc.perform(get("/api/stores/" + secondStoreId).header(HttpHeaders.AUTHORIZATION, "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("매장 B"));

        String first = "/api/stores/" + firstStoreId;
        String second = "/api/stores/" + secondStoreId;
        String auth = "Bearer " + ownerToken;
        mvc.perform(get("/api/stores").header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(jsonPath("$.data.items[0].deletable").value(true))
                .andExpect(jsonPath("$.data.items[1].deletable").value(false));
        mvc.perform(delete(second)).andExpect(status().isUnauthorized());
        mvc.perform(delete(second).header(HttpHeaders.AUTHORIZATION, "Bearer " + staffToken))
                .andExpect(status().isForbidden());
        mvc.perform(delete(second).header(HttpHeaders.AUTHORIZATION, "Bearer " + otherOwnerToken))
                .andExpect(status().isNotFound());
        jdbc.update("UPDATE staff_assignment SET deleted_at = UTC_TIMESTAMP(6) WHERE staff_id = ?", staffId);
        mvc.perform(get(first).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(jsonPath("$.data.deletable").value(false));
        mvc.perform(delete(first).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("점원 배정")));

        jdbc.update("UPDATE store SET stock_email_enabled = FALSE WHERE id = ?", secondStoreId);
        mvc.perform(get(second).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(jsonPath("$.data.deletable").value(false));
        mvc.perform(delete(second).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("재고 알림")));
        jdbc.update("UPDATE store SET stock_email_enabled = TRUE WHERE id = ?", secondStoreId);
        mvc.perform(get(second).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(jsonPath("$.data.deletable").value(true));
        mvc.perform(delete(second).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isNoContent());
        mvc.perform(delete(second).header(HttpHeaders.AUTHORIZATION, auth)).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM store_onboarding_step WHERE store_id = ?",
                Integer.class, secondStoreId)).isZero();

        long thirdStoreId = data(postJson("/api/stores", "{\"name\":\"매장 C\"}", ownerToken)
                .andExpect(status().isCreated())).get("id").asLong();
        String third = "/api/stores/" + thirdStoreId;
        mvc.perform(put(third + "/onboarding/ALERT_SETTINGS/confirmation").header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk());
        mvc.perform(get(third).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(jsonPath("$.data.deletable").value(false));
        mvc.perform(delete(third).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("첫 설정")));
    }

    @Test
    void softDeletedItemAloneBlocksStoreDeletionAndIsPreserved() throws Exception {
        long owner = createStoreOwner();
        String token = tokens.issue(sessions.start(owner, AccountRole.OWNER).principal()).accessToken();
        long id = createDeletableStore(token);

        // 품목 등록 API가 함께 만드는 현재고와 첫 설정 기록이 판정에 개입하지 않도록 한다.
        jdbc.update("""
                INSERT INTO item (store_id, name, base_unit, item_kind, created_at, updated_at, deleted_at)
                VALUES (?, '원두', 'G', 'INGREDIENT', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, id);

        assertStoreDeletionBlocked(token, id, "품목");
        assertThat(jdbc.queryForObject("""
                SELECT name FROM item WHERE store_id = ? AND deleted_at IS NOT NULL
                """, String.class, id)).isEqualTo("원두");
    }

    @Test
    void softDeletedHandoverPostAloneBlocksStoreDeletionAndIsPreserved() throws Exception {
        long owner = createStoreOwner();
        String token = tokens.issue(sessions.start(owner, AccountRole.OWNER).principal()).accessToken();
        long id = createDeletableStore(token);
        jdbc.update("""
                INSERT INTO handover_post (store_id, category, title, content, author_owner_id
                                         , created_at, updated_at, deleted_at, deleted_by_owner_id)
                VALUES (?, 'GENERAL', '마감', '마감 인수인계', ?
                      , UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), ?)
                """, id, owner, owner);

        assertStoreDeletionBlocked(token, id, "인수인계");
        assertThat(jdbc.queryForObject("""
                SELECT content
                  FROM handover_post
                 WHERE store_id = ?
                   AND author_owner_id = ?
                   AND deleted_by_owner_id = ?
                   AND deleted_at IS NOT NULL
                """, String.class, id, owner, owner)).isEqualTo("마감 인수인계");
    }

    /** 차단 사유를 추가하기 전에 점포가 삭제 가능한지 확인한다. */
    private long createDeletableStore(String token) throws Exception {
        return data(postJson("/api/stores", "{\"name\":\"이력 보존점\"}", token)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.deletable").value(true))).get("id").asLong();
    }

    /** 목록·상세와 삭제 시점의 판정이 일치하고 점포와 등록 단계가 보존되는지 확인한다. */
    private void assertStoreDeletionBlocked(String token, long id, String reason) throws Exception {
        String auth = "Bearer " + token;
        String path = "/api/stores/" + id;
        mvc.perform(get("/api/stores").header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].id").value(id))
                .andExpect(jsonPath("$.data.items[0].deletable").value(false));
        mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.deletable").value(false));
        mvc.perform(delete(path).header(HttpHeaders.AUTHORIZATION, auth))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString(reason)));
        assertThat(jdbc.queryForObject("""
                SELECT s.name
                  FROM store s
                  JOIN store_onboarding_step st ON st.store_id = s.id
                 WHERE s.id = ?
                   AND st.step_code = 'STORE_REGISTRATION'
                   AND st.completed_at IS NOT NULL
                """, String.class, id)).isEqualTo("이력 보존점");
    }

    @Test
    void deletionAndOnboardingConfirmationCannotBothSucceed() throws Exception {
        String token = tokens.issue(sessions.start(createStoreOwner(), AccountRole.OWNER).principal()).accessToken();
        long id = data(postJson("/api/stores", "{\"name\":\"동시 요청 매장\"}", token)
                .andExpect(status().isCreated())).get("id").asLong();
        String path = "/api/stores/" + id;
        String auth = "Bearer " + token;
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Integer> removal = executor.submit(() -> {
                start.await();
                return mvc.perform(delete(path).header(HttpHeaders.AUTHORIZATION, auth))
                        .andReturn().getResponse().getStatus();
            });
            Future<Integer> confirmation = executor.submit(() -> {
                start.await();
                return mvc.perform(put(path + "/onboarding/ALERT_SETTINGS/confirmation")
                        .header(HttpHeaders.AUTHORIZATION, auth)).andReturn().getResponse().getStatus();
            });
            start.countDown();
            int deleted = removal.get(10, TimeUnit.SECONDS);
            assertThat(deleted).isIn(204, 409);
            assertThat(confirmation.get(10, TimeUnit.SECONDS)).isEqualTo(deleted == 204 ? 404 : 200);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM store_onboarding_step WHERE store_id = ?",
                    Integer.class, id)).isEqualTo(deleted == 204 ? 0 : 2);
        }
    }

    @Test
    void storeCreationAndUpdateRejectUnicodeBlankNamesAndTrimOnlyTheEdges() throws Exception {
        long owner = createStoreOwner();
        String token = tokens.issue(sessions.start(owner, AccountRole.OWNER).principal()).accessToken();
        String auth = "Bearer " + token;
        String original = "전포\u00A01호점";
        JsonNode store = data(postJson("/api/stores", "{\"name\":\"\u2007 \u00A0" + original + "\u202F\"}", token)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.name").value(original)));
        String path = "/api/stores/" + store.get("id").asLong();
        for (String blank : new String[]{"\u00A0", "\u2007", "\u202F", "\uFEFF", " \u3000\u00A0 \u202F\u2007 "}) {
            String body = "{\"name\":\"" + blank + "\"}";
            for (var request : java.util.List.of(post("/api/stores"), put(path))) {
                mvc.perform(request.header(HttpHeaders.AUTHORIZATION, auth)
                                .contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                        .andExpect(jsonPath("$.errors[0].field").value("name"));
            }
        }
        assertThat(jdbc.queryForObject("SELECT name FROM store WHERE owner_id = ?", String.class, owner))
                .isEqualTo(original);
        mvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, auth)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\u202F전포 2호점\u2007 \"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.name").value("전포 2호점"));
    }

    private long createStoreOwner() {
        String email = UUID.randomUUID() + "@example.test";
        jdbc.update("""
                INSERT INTO owner (email, signup_method, password_hash, display_name, created_at, updated_at)
                VALUES (?, 'EMAIL', 'test-hash', '점주', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, email);
        return jdbc.queryForObject("SELECT id FROM owner WHERE email = ?", Long.class, email);
    }

    @Test
    void expiredOwnerCanDeleteLastEmptyStoreWithoutLosingPaymentOrEntitlement() throws Exception {
        String key = UUID.randomUUID().toString();
        long owner = createStoreOwner();
        String token = tokens.issue(sessions.start(owner, AccountRole.OWNER).principal()).accessToken();
        JsonNode store = data(postJson("/api/stores", """
                {"name":"  마지막 매장  ","areaCode":"SIM_BUSAN_JEONPO1"}
                """, token).andExpect(status().isCreated()));
        assertThat(store.get("name").asString()).isEqualTo("마지막 매장");
        jdbc.update("""
                INSERT INTO payment (owner_id, provider_code, request_key, merchant_order_id, amount, status, requested_at, approved_at)
                VALUES (?, 'KAKAOPAY', ?, ?, 10000, 'APPROVED', UTC_TIMESTAMP(6) - INTERVAL 31 DAY, UTC_TIMESTAMP(6) - INTERVAL 31 DAY)
                """, owner, key, key);
        jdbc.update("""
                INSERT INTO entitlement (owner_id, payment_id, acquired_at, starts_at, expires_at)
                SELECT owner_id, id, approved_at, approved_at, approved_at + INTERVAL 30 DAY
                  FROM payment
                 WHERE merchant_order_id = ?
                """, key);
        String path = "/api/stores/" + store.get("id").asLong();
        mvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"수정\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM store WHERE owner_id = ?", Integer.class, owner)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM entitlement WHERE owner_id = ?", Integer.class, owner)).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment WHERE owner_id = ?", Integer.class, owner)).isOne();
    }

    @Test
    void unsupportedHttpMethodsReturnCommon405AndKeepAuthenticationChecks() throws Exception {
        mvc.perform(get("/api/auth/owners/login"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(HttpHeaders.ALLOW,
                        org.hamcrest.Matchers.containsString("POST")))
                .andExpect(jsonPath("$.status").value(405))
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"))
                .andExpect(jsonPath("$.message").value("지원하지 않는 HTTP 메서드입니다."))
                .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.errors").isEmpty())
                .andExpect(jsonPath("$.traceId").isNotEmpty());

        mvc.perform(post("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        LoginSessions.Login login = sessions.start(sessionOwner(), AccountRole.OWNER);
        String accessToken = tokens.issue(login.principal()).accessToken();
        mvc.perform(post("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(HttpHeaders.ALLOW,
                        org.hamcrest.Matchers.containsString("GET")))
                .andExpect(jsonPath("$.status").value(405))
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"))
                .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.errors").isEmpty())
                .andExpect(jsonPath("$.traceId").isNotEmpty());

        mvc.perform(post("/api/auth/owners/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                {"email":"missing@example.test","password":"wrong-password"}
                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void commonConstraintsAreAppliedOnMysql84() {
        assertThat(jdbc.queryForObject("SELECT VERSION()", String.class)).startsWith("8.4.");
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE()
                """, Integer.class)).isEqualTo(34);
        // 같은 점포·작업자의 동일 요청 키를 DB에서 한 건으로 제한한다.
        assertThat(jdbc.queryForList("""
                SELECT COLUMN_NAME FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'stock_receipt_request'
                  AND INDEX_NAME = 'PRIMARY'
                """, String.class)).containsExactlyInAnyOrder("store_id", "actor_type", "actor_account_id", "request_key");
        // 판매와 출고는 API별로 같은 요청 키를 독립적으로 사용할 수 있다.
        assertThat(jdbc.queryForList("""
                SELECT COLUMN_NAME FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'stock_deduction_request'
                  AND INDEX_NAME = 'PRIMARY'
                """, String.class)).containsExactlyInAnyOrder(
                "store_id", "actor_type", "actor_account_id", "api_type", "request_key");
        assertThat(jdbc.queryForList("SELECT code FROM payment_provider_code ORDER BY code", String.class))
                .containsExactly("KAKAOPAY", "TOSS_PAY", "TOSS_PAYMENTS");
        String email = UUID.randomUUID() + "@example.test";
        String insert = """
                INSERT INTO owner (email, signup_method, password_hash, display_name, created_at, updated_at)
                VALUES (?, 'EMAIL', 'test-hash', '테스트', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """;
        jdbc.update(insert, email);
        assertThatThrownBy(() -> jdbc.update(insert, " " + email.toUpperCase(java.util.Locale.ROOT) + " "))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("""
                SELECT COLLATION_NAME FROM information_schema.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'payment' AND COLUMN_NAME = 'provider_payment_id'
                """, String.class)).isEqualTo("utf8mb4_0900_bin");
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO area_usage_reference
                  (area_code, sales_band, size_band, item_key, base_unit, period_start, period_end, average_daily_usage, source_key, is_synthetic)
                VALUES ('area', 'sales', 'size', 'coffee', 'G', '2026-03-01', '2026-03-02', -1, 'test', TRUE)
                """)).isInstanceOf(DataAccessException.class)
                .hasRootCauseMessage("Check constraint 'chk_area_usage_reference_2' is violated.");
    }

    @Test
    void staffAssignmentRevocationTakesEffectWithAnExistingJwt() throws Exception {
        String login = "staff-" + UUID.randomUUID();
        String email = UUID.randomUUID() + "@example.test";
        jdbc.update("""
                INSERT INTO owner (email, signup_method, password_hash, display_name, created_at, updated_at)
                VALUES (?, 'EMAIL', ?, '점주', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, email, passwords.encode(PASSWORD));
        Long owner = jdbc.queryForObject("SELECT id FROM owner WHERE local_email = ?", Long.class, email);
        jdbc.update("""
                INSERT INTO store (owner_id, name, created_at, updated_at)
                VALUES (?, '카페', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, owner);
        Long store = jdbc.queryForObject("SELECT id FROM store WHERE owner_id = ?", Long.class, owner);
        jdbc.update("""
                INSERT INTO staff (owner_id, login_id, password_hash, display_name, created_at, updated_at)
                VALUES (?, ?, ?, '점원', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, owner, login, passwords.encode(PASSWORD));
        Long staffId = jdbc.queryForObject("SELECT id FROM staff WHERE login_id = ?", Long.class, login);
        jdbc.update("""
                INSERT INTO staff_assignment
                  (staff_id, store_id, can_view_dashboard, can_correct_receipt, created_at, updated_at)
                VALUES (?, ?, TRUE, FALSE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, staffId, store);
        String token = data(postJson("/api/auth/staff/login", """
                {"loginId":"%s","password":"%s"}
                """.formatted(login, PASSWORD)).andExpect(status().isOk())).get("accessToken").asString();
        mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.staffContext.canViewDashboard").value(true));
        jdbc.update("UPDATE staff_assignment SET deleted_at = UTC_TIMESTAMP(6) WHERE staff_id = ?", staffId);
        mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void twoConcurrentRefreshesHaveExactlyOneWinner() throws Exception {
        LoginSessions.Login login = sessions.start(sessionOwner(), AccountRole.OWNER);
        CountDownLatch start = new CountDownLatch(1);
        Callable<LoginSessions.Login> attempt = () -> {
            start.await();
            try {
                return sessions.rotate(login.refreshCookie());
            } catch (BusinessException error) {
                assertThat(error.code()).isEqualTo(ErrorCode.UNAUTHENTICATED);
                return null;
            }
        };
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<LoginSessions.Login> first = executor.submit(attempt);
            Future<LoginSessions.Login> second = executor.submit(attempt);
            start.countDown();
            LoginSessions.Login a = first.get(10, TimeUnit.SECONDS);
            LoginSessions.Login b = second.get(10, TimeUnit.SECONDS);
            assertThat((a == null) != (b == null)).isTrue();
            LoginSessions.Login winner = a == null ? b : a;
            assertThat(sessions.rotate(winner.refreshCookie()).principal()).isEqualTo(login.principal());
        }
    }

    @Test
    void userActivityExtendsRedisButRefreshDoesNotAndExpiredSessionsRejectLongLivedTokens() throws Exception {
        LoginSessions.Login login = sessions.start(sessionOwner(), AccountRole.OWNER);
        String key = "stockflow:login:" + login.principal().sessionId();
        try {
            assertThat(redis.getExpire(key)).isBetween(10795L, 10800L);
            redis.expire(key, Duration.ofSeconds(60));
            assertThat(sessions.isActive(login.principal(), true)).isTrue();
            assertThat(redis.getExpire(key)).isBetween(10795L, 10800L);

            redis.expire(key, Duration.ofSeconds(60));
            String activity = (String) redis.opsForHash().get(key, "activity");
            Long remaining = redis.getExpire(key, TimeUnit.MILLISECONDS);
            assertThat(sessions.isActive(login.principal(), false)).isTrue();
            LoginSessions.Login rotated = sessions.rotate(login.refreshCookie());
            assertThat(redis.getExpire(key, TimeUnit.MILLISECONDS)).isPositive().isLessThanOrEqualTo(remaining);
            assertThat(redis.opsForHash().get(key, "activity")).isEqualTo(activity);

            TokenResponse token = localTokens().issue(login.principal());
            assertThat(token.expiresIn()).isEqualTo(43_200);
            redis.expireAt(key, Instant.now().minusSeconds(1));
            assertThat(sessions.isActive(login.principal(), false)).isFalse();
            assertThat(tokens.parse(token.accessToken())).isEqualTo(login.principal());
            mvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token.accessToken()))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
            mvc.perform(post("/api/auth/refresh").header(HttpHeaders.ORIGIN, System.getenv("APP_ORIGIN"))
                            .cookie(new Cookie("stockflow_refresh", rotated.refreshCookie())))
                    .andExpect(status().isUnauthorized()).andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
        } finally {
            redis.delete(key);
        }
    }

    private AccessTokens localTokens() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("local");
        return new AccessTokens(authSettings, clock, environment);
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions postJson(String path, String body, String accessToken) throws Exception {
        return mvc.perform(post(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private JsonNode data(ResultActions actions) throws Exception {
        return json.readTree(actions.andReturn().getResponse().getContentAsByteArray()).get("data");
    }

    private long sessionOwner() {
        String email = UUID.randomUUID() + "@example.test";
        jdbc.update("""
                INSERT INTO owner (email, signup_method, password_hash, display_name, created_at, updated_at)
                VALUES (?, 'EMAIL', 'test-hash', '세션 점주', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))
                """, email);
        return jdbc.queryForObject("SELECT id FROM owner WHERE email = ?", Long.class, email);
    }
}
