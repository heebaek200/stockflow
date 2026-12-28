package com.stockflow.stockflow.billing.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.repository.OwnerRepository;
import com.stockflow.stockflow.account.security.AccessTokens;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.billing.client.PortOnePaymentClient;
import com.stockflow.stockflow.billing.enums.PaymentProvider;
import com.stockflow.stockflow.billing.repository.BillingOwnerOperations;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** BILLING-05. 요청별 실제 커밋과 롤백을 관찰하기 위해 테스트 전체를 트랜잭션으로 감싸지 않는다. */
@Slf4j
@SpringBootTest(properties = {"PORTONE_KAKAO_CHANNEL_KEY=qa-kakao", "PORTONE_TOSS_CHANNEL_KEY=qa-toss"})
@AutoConfigureMockMvc
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "CI", matches = "true")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class PaymentApprovalRecoveryIntegrationTest {

    /** 이 테스트의 PortOne 클라이언트만 HTTP 대역에 연결해 실제 결제사로 요청이 나가지 않게 한다. */
    @TestConfiguration
    static class ProviderStub {
        private final RestClient.Builder builder = RestClient.builder();
        private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        @Bean
        MockRestServiceServer paymentServer() {
            return server;
        }

        @Bean
        @Primary
        PortOnePaymentClient paymentClient() {
            return new PortOnePaymentClient(builder, "qa-store", "");
        }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired OwnerRepository owners;
    @Autowired LoginSessions sessions;
    @Autowired AccessTokens tokens;
    @Autowired MockRestServiceServer server;
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager entityManager;
    @Autowired PaymentTransactions transactions;
    @MockitoSpyBean BillingOwnerOperations ownerOperations;

    private enum Scenario { FIRST, CONCURRENT, RENEWAL, RESPONSE_LOST }

    /** 승인 조회 응답이 유실돼도 결제 실패로 확정하지 않고 동일 주문의 재조회로 복구한다. */
    @ParameterizedTest
    @EnumSource(value = PaymentProvider.class, names = {"KAKAOPAY", "TOSS_PAY"})
    void 결제사_응답이_유실되면_미확정_상태를_유지하고_재확인으로_복구한다(PaymentProvider provider) throws Exception {
        verifyRecovery(provider, Scenario.RESPONSE_LOST);
    }

    /** 외부 승인 거래는 하나이며, 저장 실패 후 같은 거래를 재조회하고 확정 이후에는 DB 결과를 재사용한다. */
    @ParameterizedTest
    @EnumSource(value = PaymentProvider.class, names = {"KAKAOPAY", "TOSS_PAY"})
    void 승인_저장_실패_후_동일_결제를_재확인하면_이용권을_한번만_지급한다(PaymentProvider provider) throws Exception {
        verifyRecovery(provider, Scenario.FIRST);
    }

    /** 두 요청이 모두 미확정 결제를 조회한 뒤 승인 트랜잭션에서 경합하도록 한다. */
    @ParameterizedTest
    @EnumSource(value = PaymentProvider.class, names = {"KAKAOPAY", "TOSS_PAY"})
    void 저장_실패_후_동시에_재확인해도_같은_이용권을_반환한다(PaymentProvider provider) throws Exception {
        verifyRecovery(provider, Scenario.CONCURRENT);
    }

    /** 기존 이용권은 롤백과 복구 과정 내내 유지되고 그 만료 시각부터 한 번만 연장된다. */
    @ParameterizedTest
    @EnumSource(value = PaymentProvider.class, names = {"KAKAOPAY", "TOSS_PAY"})
    void 저장_실패_후_복구하면_기존_만료_시각부터_30일만_연장한다(PaymentProvider provider) throws Exception {
        verifyRecovery(provider, Scenario.RENEWAL);
    }

    /** 결제 준비, 장애 주입, 복구, 확정 결과 재사용을 모든 시나리오에서 같은 조건으로 검증한다. */
    private void verifyRecovery(PaymentProvider provider, Scenario scenario) throws Exception {
        String key = UUID.randomUUID().toString();
        long ownerId = owners.saveAndFlush(Owner.directSignup(key + "@example.test", "승인 복구", "unused")).getId();
        ExistingEntitlement previous = scenario == Scenario.RENEWAL ? grantActive(ownerId, provider) : null;
        int existingCount = previous == null ? 0 : 1;
        AccountPrincipal principal = sessions.start(ownerId, AccountRole.OWNER).principal();
        try {
            String auth = "Bearer " + tokens.issue(principal).accessToken();
            MvcResult prepared = mvc.perform(post("/api/payments").header("Authorization", auth)
                            .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"provider\":\"" + provider + "\"}"))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("PENDING"))
                    .andReturn();
            JsonNode data = json.readTree(prepared.getResponse().getContentAsByteArray()).get("data");
            long paymentId = data.get("paymentId").asLong();
            String orderId = data.at("/checkout/paymentId").asString();
            String path = "/api/payments/" + paymentId + "/approve";
            String transactionId = "paid-" + key;
            String channel = provider == PaymentProvider.KAKAOPAY ? "qa-kakao" : "qa-toss";
            String paid = """
                    {"id":"%s","transactionId":"%s","status":"PAID","storeId":"qa-store",
                     "currency":"KRW","channel":{"key":"%s"},"amount":{"total":9900}}
                    """.formatted(orderId, transactionId, channel);
            PaymentState pending = readState(ownerId, paymentId, "준비");
            assertThat(pending).isEqualTo(new PaymentState(paymentId, orderId, "PENDING", null, null,
                    paymentId, existingCount + 1, existingCount, null, null, null));

            if (scenario == Scenario.RESPONSE_LOST) {
                server.expect(requestTo("https://api.portone.io/payments/" + orderId))
                        .andExpect(method(HttpMethod.GET))
                        .andExpect(request -> log.info("BILLING-05 결제사 대역 GET {} 응답 유실", request.getURI().getPath()))
                        .andRespond(withException(new SocketTimeoutException("BILLING-05 응답 유실")));
                mvc.perform(post(path).header("Authorization", auth))
                        .andExpect(status().isServiceUnavailable())
                        .andExpect(jsonPath("$.code").value("PAYMENT_RESULT_UNCONFIRMED"));
            } else {
                failOnceBeforeCommit(ownerId, paymentId, existingCount);
                expectPaidLookup(orderId, paid, 1);
                MvcResult failed = mvc.perform(post(path).header("Authorization", auth))
                        .andExpect(status().isInternalServerError())
                        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                        .andExpect(jsonPath("$.message").value("문의해주세요.")).andReturn();
                assertThat(failed.getResolvedException()).isInstanceOf(PaymentApprovalPersistenceException.class)
                        .hasRootCauseMessage("BILLING-05 저장 실패");
            }
            server.verify();
            String stage = scenario == Scenario.RESPONSE_LOST ? "503 결과 미확정" : "500 롤백";
            assertThat(readState(ownerId, paymentId, stage)).as(stage).isEqualTo(pending);
            if (previous != null) assertThat(readEntitlement(previous.paymentId())).isEqualTo(previous);

            server.reset();
            boolean concurrent = scenario == Scenario.CONCURRENT;
            expectPaidLookup(orderId, paid, concurrent ? 2 : 1);
            LocalDateTime expiresAt = concurrent ? confirmTogether(auth, path, paymentId) : confirm(auth, path, paymentId);
            server.verify();
            PaymentState recovered = readState(ownerId, paymentId, "200 재확인 " + scenario);
            assertThat(recovered.id()).isEqualTo(paymentId);
            assertThat(recovered.orderId()).isEqualTo(orderId);
            assertThat(recovered.transactionId()).isEqualTo(transactionId);
            assertThat(recovered.status()).isEqualTo("APPROVED");
            assertThat(recovered.approvedAt()).isNotNull();
            assertThat(recovered.pendingId()).isNull();
            assertThat(recovered.paymentCount()).isEqualTo(existingCount + 1);
            assertThat(recovered.entitlementCount()).isEqualTo(existingCount + 1);
            assertThat(recovered.entitlementId()).isNotNull();
            assertThat(recovered.expiresAt()).isEqualTo(expiresAt);
            if (previous != null) {
                assertThat(readEntitlement(previous.paymentId())).isEqualTo(previous);
                assertThat(recovered.startsAt()).isEqualTo(previous.expiresAt());
                assertThat(recovered.expiresAt()).isEqualTo(previous.expiresAt().plusDays(30));
            }

            // 허용된 GET을 모두 소진했으므로 확정된 결제에 외부 요청이 추가되면 대역이 실패한다.
            assertThat(confirm(auth, path, paymentId)).isEqualTo(expiresAt);
            server.verify();
            assertThat(readState(ownerId, paymentId, "200 반복")).as("반복 승인 후 결제와 이용권").isEqualTo(recovered);
            if (previous != null) assertThat(readEntitlement(previous.paymentId())).isEqualTo(previous);
        } finally {
            server.reset();
            sessions.revoke(principal);
        }
    }

    /** 이미 5일간 사용한 별도 결제를 만들어 갱신 대상 이용권이 유효한 상태에서 시작한다. */
    private ExistingEntitlement grantActive(long ownerId, PaymentProvider provider) {
        String key = UUID.randomUUID().toString();
        LocalDateTime approvedAt = LocalDateTime.now(ZoneOffset.UTC).minusDays(5).withNano(0);
        long id = transactions.prepare(ownerId, provider, key, "previous-" + key, 9_900L, approvedAt).payment().getId();
        transactions.approve(ownerId, id, "paid-" + key, approvedAt);
        ExistingEntitlement previous = readEntitlement(id);
        assertThat(previous.expiresAt()).isAfter(LocalDateTime.now(ZoneOffset.UTC));
        log.info("BILLING-05 기존 이용권 {}", previous);
        return previous;
    }

    /** 신규 결제의 상태와 별도로 기존 이용권의 식별자와 전체 기간이 보존되는지 확인한다. */
    private ExistingEntitlement readEntitlement(long paymentId) {
        return jdbc.queryForObject("""
                SELECT id, acquired_at, starts_at, expires_at FROM entitlement WHERE payment_id=?
                """, (rs, row) -> new ExistingEntitlement(paymentId, rs.getLong("id"),
                rs.getObject("acquired_at", LocalDateTime.class), rs.getObject("starts_at", LocalDateTime.class),
                rs.getObject("expires_at", LocalDateTime.class)), paymentId);
    }

    /** 참조 해제까지 실제로 실행한 뒤 MySQL에 반영된 미커밋 상태를 확인하고 첫 요청에만 장애를 주입한다. */
    private void failOnceBeforeCommit(long ownerId, long paymentId, int existingCount) {
        doAnswer(invocation -> {
            invocation.callRealMethod();
            entityManager.flush();
            PaymentState staged = readState(ownerId, paymentId, "장애 주입 직전 미커밋");
            assertThat(staged.status()).isEqualTo("APPROVED");
            assertThat(staged.pendingId()).isNull();
            assertThat(staged.entitlementId()).isNotNull();
            assertThat(staged.entitlementCount()).isEqualTo(existingCount + 1);
            throw new DataAccessResourceFailureException("BILLING-05 저장 실패");
        }).doCallRealMethod().when(ownerOperations).clearPendingPayment(ownerId, paymentId);
    }

    /** 두 재확인이 모두 같은 주문을 조회할 때까지 응답을 보류해 순차 실행으로 통과하는 것을 방지한다. */
    private void expectPaidLookup(String orderId, String paid, int count) {
        CountDownLatch arrivals = new CountDownLatch(count);
        server.expect(ExpectedCount.times(count), requestTo("https://api.portone.io/payments/" + orderId))
                .andExpect(method(HttpMethod.GET))
                .andRespond(request -> {
                    log.info("BILLING-05 결제사 대역 {} {}", request.getMethod(), request.getURI().getPath());
                    arrivals.countDown();
                    try {
                        assertThat(arrivals.await(10, TimeUnit.SECONDS)).as("동일 주문 재조회 도착").isTrue();
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IOException("결제 재조회 대기 중단", interrupted);
                    }
                    return withSuccess(paid, MediaType.APPLICATION_JSON).createResponse(request);
                });
    }

    /** 같은 인증과 결제 ID로 요청한 두 승인 응답이 모두 성공하고 만료 시각이 일치해야 한다. */
    private LocalDateTime confirmTogether(String auth, String path, long paymentId) throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<LocalDateTime> first = pool.submit(() -> confirm(auth, path, paymentId));
            Future<LocalDateTime> second = pool.submit(() -> confirm(auth, path, paymentId));
            LocalDateTime expiresAt = first.get(30, TimeUnit.SECONDS);
            assertThat(second.get(30, TimeUnit.SECONDS)).isEqualTo(expiresAt);
            return expiresAt;
        }
    }

    /** 승인 응답의 만료 시각을 DB 저장 기준인 UTC로 변환한다. */
    private LocalDateTime confirm(String auth, String path, long paymentId) throws Exception {
        MvcResult result = mvc.perform(post(path).header("Authorization", auth))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentId").value(paymentId))
                .andExpect(jsonPath("$.data.status").value("APPROVED")).andReturn();
        String expiresAt = json.readTree(result.getResponse().getContentAsByteArray())
                .at("/data/entitlement/expiresAt").asString();
        return OffsetDateTime.parse(expiresAt).withOffsetSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    /** 대상 결제의 단일 행과 점주 전체 건수를 함께 조회해 중복 결제와 중복 지급을 검출한다. */
    private PaymentState readState(long ownerId, long paymentId, String stage) {
        PaymentState state = jdbc.queryForObject("""
                SELECT p.id, p.merchant_order_id, p.status, p.provider_payment_id, p.approved_at,
                       o.pending_payment_id, e.id AS entitlement_id, e.starts_at, e.expires_at,
                       (SELECT COUNT(*) FROM payment WHERE owner_id=o.id) AS payment_count,
                       (SELECT COUNT(*) FROM entitlement WHERE owner_id=o.id) AS entitlement_count
                FROM owner o JOIN payment p ON p.owner_id=o.id
                LEFT JOIN entitlement e ON e.payment_id=p.id
                WHERE o.id=? AND p.id=?
                """, (rs, row) -> new PaymentState(rs.getLong("id"), rs.getString("merchant_order_id"),
                rs.getString("status"), rs.getString("provider_payment_id"), rs.getObject("approved_at", LocalDateTime.class),
                rs.getObject("pending_payment_id", Long.class), rs.getInt("payment_count"), rs.getInt("entitlement_count"),
                rs.getObject("entitlement_id", Long.class), rs.getObject("starts_at", LocalDateTime.class),
                rs.getObject("expires_at", LocalDateTime.class)), ownerId, paymentId);
        log.info("BILLING-05 {} {}", stage, state);
        return state;
    }

    private record PaymentState(long id, String orderId, String status, String transactionId,
                                LocalDateTime approvedAt, Long pendingId, int paymentCount, int entitlementCount,
                                Long entitlementId, LocalDateTime startsAt, LocalDateTime expiresAt) {}

    private record ExistingEntitlement(long paymentId, long id, LocalDateTime acquiredAt,
                                       LocalDateTime startsAt, LocalDateTime expiresAt) {}
}
