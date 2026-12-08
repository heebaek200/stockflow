package com.stockflow.stockflow.billing.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.repository.OwnerRepository;
import com.stockflow.stockflow.billing.entity.Payment;
import com.stockflow.stockflow.billing.entity.Refund;
import com.stockflow.stockflow.billing.enums.PaymentProvider;
import com.stockflow.stockflow.billing.enums.PaymentStatus;
import com.stockflow.stockflow.billing.enums.RefundStatus;
import com.stockflow.stockflow.billing.repository.EntitlementRepository;
import com.stockflow.stockflow.billing.repository.PaymentRepository;
import com.stockflow.stockflow.billing.repository.RefundRepository;
import java.time.LocalDateTime;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.springframework.jdbc.core.JdbcTemplate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("ci")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@EnabledIfEnvironmentVariable(named = "CI", matches = "true")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class PaymentTransactionsConcurrencyIntegrationTest {

    private static final int REQUEST_COUNT = 8;
    private static final long AMOUNT = 9_900L;

    @Autowired
    private PaymentTransactions transactions;

    @Autowired
    private OwnerRepository owners;

    @Autowired
    private PaymentRepository payments;

    @Autowired
    private EntitlementRepository entitlements;

    @Autowired
    private RefundRepository refunds;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void 같은_점주_준비와_승인_동시요청은_결제와_이용권을_한건만_만든다() throws Exception {
        String suffix = UUID.randomUUID().toString();
        Owner owner = owners.saveAndFlush(Owner.directSignup(
                "billing-concurrency-" + suffix + "@example.test",
                "동시 요청 검증",
                "not-used-for-login"
        ));
        long ownerId = owner.getId();
        String requestKey = "concurrency-" + suffix;
        LocalDateTime requestedAt = LocalDateTime.of(2026, 12, 8, 12, 0);

        List<PaymentTransactions.PreparedPayment> prepared = runTogether(REQUEST_COUNT, index ->
                transactions.prepare(
                        ownerId,
                        PaymentProvider.TOSS_PAY,
                        requestKey,
                        "order-" + suffix,
                        AMOUNT,
                        requestedAt
                ));

        assertThat(prepared).hasSize(REQUEST_COUNT);
        assertThat(prepared).extracting(result -> result.payment().getId()).containsOnly(prepared.getFirst().payment().getId());
        assertThat(prepared.stream().filter(PaymentTransactions.PreparedPayment::created).count()).isEqualTo(1);

        long paymentId = prepared.getFirst().payment().getId();
        assertThat(payments.findByOwnerAndRequestKey(ownerId, requestKey)).isPresent();
        assertThat(payments.findAllByOwner_IdOrderByRequestedAtDescIdDesc(ownerId, PageRequest.of(0, 20)))
                .hasSize(1);

        LocalDateTime approvedAt = LocalDateTime.of(2026, 12, 8, 12, 1);
        List<Payment> approved = runTogether(REQUEST_COUNT, index ->
                transactions.approve(ownerId, paymentId, "provider-transaction-" + suffix, approvedAt));

        assertThat(approved).hasSize(REQUEST_COUNT);
        assertThat(approved).allSatisfy(payment -> assertThat(payment.getStatus()).isEqualTo(PaymentStatus.APPROVED));
        assertThat(entitlements.existsByPaymentId(paymentId)).isTrue();
        assertThat(entitlements.findAllByOwnerId(ownerId)).hasSize(1);
    }

    @Test
    void 같은_환불_요청키의_동시요청은_환불행과_처리중_참조를_한건만_만든다() throws Exception {
        String suffix = UUID.randomUUID().toString();
        Owner owner = owners.saveAndFlush(Owner.directSignup(
                "billing-refund-concurrency-" + suffix + "@example.test",
                "환불 동시 요청 검증",
                "not-used-for-login"
        ));
        long ownerId = owner.getId();
        LocalDateTime requestedAt = LocalDateTime.ofInstant(Instant.now(), ZoneOffset.UTC).withNano(0);
        String paymentKey = "refund-payment-" + suffix;
        Payment payment = transactions.prepare(
                ownerId, PaymentProvider.KAKAOPAY, paymentKey, "refund-order-" + suffix,
                AMOUNT, requestedAt
        ).payment();
        LocalDateTime approvedAt = requestedAt.plusSeconds(1);
        transactions.approve(ownerId, payment.getId(), "refund-transaction-" + suffix, approvedAt);

        String refundKey = "refund-request-" + suffix;
        List<PaymentTransactions.PreparedRefund> attempts = runTogether(REQUEST_COUNT, index ->
                transactions.prepareRefund(
                        ownerId, payment.getId(), refundKey, UUID.randomUUID().toString(),
                        approvedAt.plusSeconds(2)
                ));

        assertThat(attempts).hasSize(REQUEST_COUNT);
        assertThat(attempts).extracting(attempt -> attempt.refund().getId())
                .containsOnly(attempts.getFirst().refund().getId());
        assertThat(attempts.stream().filter(PaymentTransactions.PreparedRefund::created).count()).isEqualTo(1);
        assertThat(refunds.countByPayment_Id(payment.getId())).isEqualTo(1);
        assertThat(attempts).allSatisfy(attempt ->
                assertThat(attempt.refund().getStatus()).isEqualTo(RefundStatus.PENDING));
    }

    @Test
    void 전액_환불_확정은_환불상태와_이용권_원복을_한번만_반영한다() {
        String suffix = UUID.randomUUID().toString();
        Owner owner = owners.saveAndFlush(Owner.directSignup(
                "billing-refund-success-" + suffix + "@example.test",
                "환불 확정 검증",
                "not-used-for-login"
        ));
        long ownerId = owner.getId();
        LocalDateTime requestedAt = LocalDateTime.ofInstant(Instant.now(), ZoneOffset.UTC).withNano(0);
        Payment payment = transactions.prepare(
                ownerId, PaymentProvider.TOSS_PAY, "pay-" + suffix, "order-" + suffix,
                AMOUNT, requestedAt
        ).payment();
        LocalDateTime approvedAt = requestedAt.plusSeconds(1);
        transactions.approve(ownerId, payment.getId(), "refund-success-tx-" + suffix, approvedAt);

        PaymentTransactions.PreparedRefund attempt = transactions.prepareRefund(
                ownerId, payment.getId(), "refund-" + suffix, UUID.randomUUID().toString(),
                approvedAt.plusSeconds(1)
        );
        Refund resolved = transactions.resolveRefund(
                ownerId, payment.getId(), attempt.refund().getId(), RefundStatus.SUCCEEDED,
                "portone-cancellation-" + suffix, approvedAt.plusSeconds(2)
        );
        Refund duplicate = transactions.resolveRefund(
                ownerId, payment.getId(), attempt.refund().getId(), RefundStatus.SUCCEEDED,
                "portone-cancellation-" + suffix, approvedAt.plusSeconds(3)
        );

        assertThat(resolved.getStatus()).isEqualTo(RefundStatus.SUCCEEDED);
        assertThat(duplicate.getResolvedAt()).isEqualTo(resolved.getResolvedAt());
        assertThat(refunds.countByPayment_Id(payment.getId())).isEqualTo(1);
        assertThat(entitlements.findLatestUnexpiredExpiresAt(ownerId, approvedAt.plusSeconds(3))).isNull();
        assertThat(jdbc.queryForObject(
                "SELECT pending_refund_id FROM owner WHERE id = ?", Long.class, ownerId)).isNull();
    }

    private static <T> List<T> runTogether(int count, ConcurrentCall<T> call) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(count);
        CountDownLatch ready = new CountDownLatch(count);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();
        try {
            for (int index = 0; index < count; index++) {
                int requestNumber = index;
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("동시 요청 시작 신호를 기다리다 시간이 초과됐습니다.");
                    }
                    return call.run(requestNumber);
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            start.countDown();
            executor.shutdownNow();
            executor.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    @FunctionalInterface
    private interface ConcurrentCall<T> {
        T run(int requestNumber) throws Exception;
    }
}
