package com.stockflow.stockflow.billing.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.repository.OwnerRepository;
import com.stockflow.stockflow.billing.entity.Payment;
import com.stockflow.stockflow.billing.enums.PaymentProvider;
import com.stockflow.stockflow.billing.enums.PaymentStatus;
import com.stockflow.stockflow.billing.repository.EntitlementRepository;
import com.stockflow.stockflow.billing.repository.PaymentRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
