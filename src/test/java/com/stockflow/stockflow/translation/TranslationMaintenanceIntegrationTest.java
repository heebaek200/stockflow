package com.stockflow.stockflow.translation;

import static org.assertj.core.api.Assertions.*;
import com.stockflow.stockflow._core.ai.*;
import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.translation.dto.TranslationKey;
import com.stockflow.stockflow.translation.entity.TranslationResourceType;
import com.stockflow.stockflow.translation.provider.*;
import com.stockflow.stockflow.translation.service.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.context.annotation.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import tools.jackson.databind.json.JsonMapper;

/** 폐기 가능한 MySQL·Redis와 공급자 대역만 사용한다. 기존 단계 테스트는 실행하지 않는다. */
@SpringBootTest(properties={"stockflow.ai.enabled=false","stockflow.ai.timeout=1s","stockflow.translation.enabled=true",
        "stockflow.translation.policy-version=maintenance-v1","stockflow.translation.max-batch-items=20",
        "stockflow.translation.max-attempts=2","stockflow.translation.retry-backoff=1ms",
        "stockflow.translation.lease-duration=5s","stockflow.translation.workers=2","stockflow.translation.project-id=translation-maintenance-test",
        "stockflow.translation.schedule.recovery-cron=0 * * * * *","stockflow.translation.schedule.cleanup-cron=0 0 0 * * *",
        "stockflow.translation.schedule.recovery-batch-size=20","stockflow.translation.schedule.cleanup-batch-size=2",
        "stockflow.translation.schedule.cleanup-lease-duration=5s"})
@ActiveProfiles("ci") @Import(TranslationMaintenanceIntegrationTest.ProviderConfiguration.class)
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
@EnabledIfEnvironmentVariable(named="RUN_TRANSLATION_MAINTENANCE_TESTS",matches="true")
class TranslationMaintenanceIntegrationTest {
    private static final Path APPROVAL=approvalFile();
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired TranslationStorage storage;
    @Autowired TranslationMaintenanceStore store;
    @Autowired TranslationMaintenanceScheduler scheduler;
    @Autowired FakeProvider provider;
    private record Job(AccountPrincipal principal,TranslationKey key,long id) {}
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        registry.add("stockflow.translation.approval-file",()->APPROVAL.toString());
    }
    @TestConfiguration(proxyBeanMethods=false) static class ProviderConfiguration {
        @Bean ProjectAiBudget budget(StringRedisTemplate redis) { return new ProjectAiBudget(redis,new AiBudgetProperties(
                "translation-maintenance-test",15,500,250000,10,400,200000,5,100,50000)); }
        @Bean FakeProvider fakeProvider(ProjectAiBudget budget) { return new FakeProvider(budget); }
    }
    static class FakeProvider implements TranslationProvider {
        final ProjectAiBudget budget;
        final AtomicInteger calls=new AtomicInteger();
        volatile CountDownLatch entered,release;
        FakeProvider(ProjectAiBudget budget) { this.budget=budget; }
        public Result translate(String language,List<Item> items,AttemptGuard guard) {
            try {
                var reservation=budget.reserve(ProjectAiBudget.Feature.TRANSLATION,100);
                guard.beforeAttempt(); guard.beforeSend(); budget.confirm(reservation);
                calls.incrementAndGet();
                if(entered!=null) { entered.countDown(); if(!release.await(5,TimeUnit.SECONDS)) throw new AssertionError("공급자 대역 대기 초과"); }
                Map<String,String> text=new HashMap<>(); items.forEach(item->text.put(item.key(),"Translated "+item.text()));
                budget.settle(reservation,80L); return new Result(text,Set.of(),null);
            } catch(AiBudgetDenied denied) { return new Result(Map.of(),Set.of(),new Failure("QUOTA_LIMITED",false)); }
            catch(InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new AssertionError(interrupted); }
        }
    }
    @BeforeEach void reset() throws Exception {
        jdbc.update("DELETE FROM translation_entry"); jdbc.update("DELETE FROM translation_cleanup_lease");
        var keys=redis.keys("stockflow:ai:{translation-maintenance-test}:*"); if(!keys.isEmpty()) redis.delete(keys);
        var locks=redis.keys("stockflow:translation:{translation-maintenance-test}:*"); if(!locks.isEmpty()) redis.delete(locks);
        provider.calls.set(0); provider.entered=null; provider.release=null; approve(List.of());
    }
    @AfterAll static void removeApproval() throws Exception { Files.deleteIfExists(APPROVAL); }
    @Test void persistedPendingJobsRecoverInBatchWithoutClientAndReuseCompletedResults() throws Exception {
        var a=job(); var b=secondField(a); approve(List.of(a,b));
        scheduler.recover(); completed(a,b);
        assertThat(provider.calls.get()).isEqualTo(1);
        scheduler.recover(); Thread.sleep(100);
        assertThat(provider.calls.get()).isEqualTo(1);
        assertThat(storage.findReusable(a.principal(),a.key())).contains("Translated 합성 제목");
        assertThat(jdbc.queryForObject("SELECT SUM(attempt_count) FROM translation_entry",Long.class)).isEqualTo(2);
    }
    @Test void expiredJobIsClaimedOnlyOnceByCompetingServersAndOldGenerationCannotSave() throws Exception {
        var a=job(); approve(List.of(a));
        var old=storage.claim(a.principal(),a.key(),Duration.ofSeconds(5)).orElseThrow();
        jdbc.update("UPDATE translation_entry SET lease_until=TIMESTAMPADD(SECOND,-1,UTC_TIMESTAMP(6)) WHERE id=?",a.id());
        provider.entered=new CountDownLatch(1); provider.release=new CountDownLatch(1);
        var pool=Executors.newFixedThreadPool(2);
        try {
            var first=pool.submit(scheduler::recover); var second=pool.submit(scheduler::recover); first.get(); second.get();
            assertThat(provider.entered.await(5,TimeUnit.SECONDS)).isTrue();
            assertThat(storage.complete(a.principal(),old,"이전 세대 결과")).isFalse();
            provider.release.countDown(); completed(a);
            assertThat(provider.calls.get()).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT fence FROM translation_entry WHERE id=?",Long.class,a.id())).isEqualTo(old.fence()+1);
        } finally { provider.release.countDown(); pool.shutdownNow(); }
    }
    @Test void activeFuturePermanentAndOldPolicyJobsAreExcludedAndExpiredExhaustionTerminates() {
        var active=job(); storage.claim(active.principal(),active.key(),Duration.ofSeconds(5));
        var future=job(); jdbc.update("UPDATE translation_entry SET status='FAILED',next_attempt_at=TIMESTAMPADD(HOUR,1,UTC_TIMESTAMP(6)) WHERE id=?",future.id());
        var permanent=job(); jdbc.update("UPDATE translation_entry SET status='FAILED',next_attempt_at=NULL WHERE id=?",permanent.id());
        var exhausted=job(); var old=storage.claim(exhausted.principal(),exhausted.key(),Duration.ofSeconds(5)).orElseThrow();
        jdbc.update("UPDATE translation_entry SET attempt_count=2,lease_until=TIMESTAMPADD(SECOND,-1,UTC_TIMESTAMP(6)) WHERE id=?",exhausted.id());
        var oldPolicy=job(); jdbc.update("UPDATE translation_entry SET policy_version='old-policy' WHERE id=?",oldPolicy.id());
        scheduler.recover();
        assertThat(provider.calls.get()).isZero();
        assertThat(status(active)).isEqualTo("PROCESSING"); assertThat(status(future)).isEqualTo("FAILED");
        assertThat(status(permanent)).isEqualTo("FAILED"); assertThat(status(oldPolicy)).isEqualTo("PENDING");
        assertThat(status(exhausted)).isEqualTo("FAILED"); assertThat(storage.complete(exhausted.principal(),old,"지연 결과")).isFalse();
    }
    @Test void dueRetryRecoversWithoutResettingAttemptBudget() throws Exception {
        var a=job(); approve(List.of(a));
        jdbc.update("UPDATE translation_entry SET status='FAILED',attempt_count=1,next_attempt_at=TIMESTAMPADD(SECOND,-1,UTC_TIMESTAMP(6)) WHERE id=?",a.id());
        scheduler.recover(); completed(a);
        assertThat(provider.calls.get()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT attempt_count FROM translation_entry WHERE id=?",Integer.class,a.id())).isEqualTo(2);
    }
    @Test void deniedCandidatesCannotStarveLaterRecoverableJobs() throws Exception {
        for(int i=0;i<20;i++) {
            var denied=job(); jdbc.update("UPDATE translation_entry SET requested_by_id=9223372036854775806 WHERE id=?",denied.id());
        }
        var allowed=job(); approve(List.of(allowed));
        scheduler.recover(); assertThat(provider.calls.get()).isZero();
        scheduler.recover(); completed(allowed);
        assertThat(provider.calls.get()).isEqualTo(1);
    }
    @Test void approvalWithdrawalAndMissingRequesterBlockRecoveredTransmission() throws Exception {
        var unapproved=job(); var missing=job(); approve(List.of(missing));
        jdbc.update("UPDATE translation_entry SET requested_by_id=9223372036854775806 WHERE id=?",missing.id());
        scheduler.recover(); await(()->status(unapproved).equals("FAILED"));
        assertThat(provider.calls.get()).isZero();
        assertThat(jdbc.queryForObject("SELECT failure_code FROM translation_entry WHERE id=?",String.class,unapproved.id())).isEqualTo("TRANSMISSION_NOT_APPROVED");
        assertThat(status(missing)).isEqualTo("PENDING");
    }
    @Test void recoveredWorkStillUsesSharedProjectBudget() throws Exception {
        var a=job(); approve(List.of(a));
        String day=LocalDate.now(ZoneId.of("America/Los_Angeles")).toString();
        redis.opsForHash().put("stockflow:ai:{translation-maintenance-test}:day:"+day,"project","500");
        scheduler.recover(); await(()->status(a).equals("FAILED"));
        assertThat(provider.calls.get()).isZero();
        assertThat(jdbc.queryForObject("SELECT failure_code FROM translation_entry WHERE id=?",String.class,a.id())).isEqualTo("QUOTA_LIMITED");
        assertThat(jdbc.queryForObject("SELECT attempt_count FROM translation_entry WHERE id=?",Integer.class,a.id())).isZero();
    }
    @Test void cleanupHasOneOwnerDeletesInBoundedBatchesAndRecordsCompletionOnlyAtEnd() throws Exception {
        var valid=job(); var invalid=job(); invalidate(invalid); var b=job(); invalidate(b); var c=job(); invalidate(c);
        var pool=Executors.newFixedThreadPool(2);
        try {
            var f1=pool.submit(()->store.claimCleanup(Duration.ofSeconds(5),false));
            var f2=pool.submit(()->store.claimCleanup(Duration.ofSeconds(5),false));
            var owners=java.util.stream.Stream.of(f1.get(),f2.get()).flatMap(Optional::stream).toList();
            assertThat(owners).hasSize(1); var lease=owners.getFirst();
            assertThat(store.deleteBatch(lease,2)).isEqualTo(new TranslationMaintenanceStore.Batch(true,2,false));
            assertThat(jdbc.queryForObject("SELECT last_completed_at IS NULL FROM translation_cleanup_lease",Boolean.class)).isTrue();
            assertThat(store.deleteBatch(lease,2)).isEqualTo(new TranslationMaintenanceStore.Batch(true,1,true));
            assertThat(status(valid)).isEqualTo("PENDING");
            assertThat(store.claimCleanup(Duration.ofSeconds(5),false)).isEmpty();
        } finally { pool.shutdownNow(); }
    }
    @Test void failedCleanupResumesAfterLeaseExpiryWithoutReexposingInvalidResult() {
        var a=job(); var work=storage.claim(a.principal(),a.key(),Duration.ofSeconds(5)).orElseThrow();
        assertThat(storage.complete(a.principal(),work,"합성 번역")).isTrue(); invalidate(a);
        var abandoned=store.claimCleanup(Duration.ofSeconds(5),false).orElseThrow();
        assertThat(store.claimCleanup(Duration.ofSeconds(5),true)).isEmpty();
        assertThat(storage.findReusable(a.principal(),a.key())).isEmpty();
        jdbc.update("UPDATE translation_cleanup_lease SET lease_until=TIMESTAMPADD(SECOND,-1,UTC_TIMESTAMP(6))");
        var recovered=store.claimCleanup(Duration.ofSeconds(5),true).orElseThrow();
        assertThat(recovered.fence()).isEqualTo(abandoned.fence()+1);
        assertThat(store.deleteBatch(abandoned,2).owned()).isFalse();
        assertThat(store.deleteBatch(recovered,2).completed()).isTrue();
        assertThat(storage.entry(a.id())).isEmpty(); assertThat(provider.calls.get()).isZero();
    }
    @Test void missedDailyCleanupRunsOnRecoveryAndNeverDeletesCurrentSuccessfulCache() {
        var invalid=job(); invalidate(invalid); var valid=job();
        var lease=storage.claim(valid.principal(),valid.key(),Duration.ofSeconds(5)).orElseThrow();
        storage.complete(valid.principal(),lease,"보존할 번역");
        jdbc.update("UPDATE translation_entry SET invalidated_at=TIMESTAMPADD(HOUR,-23,UTC_TIMESTAMP(6)) WHERE id=?",invalid.id());
        scheduler.recover();
        assertThat(storage.entry(invalid.id())).isEmpty();
        assertThat(storage.findReusable(valid.principal(),valid.key())).contains("보존할 번역");
        assertThat(provider.calls.get()).isZero();
        var later=job(); invalidate(later); scheduler.cleanupDaily();
        assertThat(storage.entry(later.id())).isPresent();
        jdbc.update("UPDATE translation_cleanup_lease SET last_completed_at=TIMESTAMPADD(DAY,-1,UTC_TIMESTAMP(6))");
        scheduler.cleanupDaily(); assertThat(storage.entry(later.id())).isEmpty();
    }
    @Test void overdueInvalidRowsRemainHiddenUntilPhysicalDeletion() {
        var a=job(); invalidate(a);
        jdbc.update("UPDATE translation_entry SET invalidated_at=TIMESTAMPADD(HOUR,-25,UTC_TIMESTAMP(6)) WHERE id=?",a.id());
        store.claimCleanup(Duration.ofSeconds(5),false); // 장애로 중단된 서버의 아직 유효한 임대
        scheduler.cleanupDaily(); assertThat(store.overdueCount()).isEqualTo(1);
        assertThat(storage.findReusable(a.principal(),a.key())).isEmpty();
        jdbc.update("UPDATE translation_cleanup_lease SET lease_until=TIMESTAMPADD(SECOND,-1,UTC_TIMESTAMP(6))");
        scheduler.recover(); assertThat(store.overdueCount()).isZero(); assertThat(storage.entry(a.id())).isEmpty();
    }
    @Test @ExtendWith(OutputCaptureExtension.class)
    void sqlCleanupFailureIsDetectedAndResumedWithoutLoggingExceptionDetail(CapturedOutput output) {
        var a=job(); invalidate(a);
        jdbc.execute("CREATE TRIGGER translation_cleanup_test_failure BEFORE DELETE ON translation_entry FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='PRIVATE_CLEANUP_DETAIL'");
        try {
            scheduler.cleanupDaily();
            assertThat(storage.entry(a.id())).isPresent(); assertThat(storage.findReusable(a.principal(),a.key())).isEmpty();
            assertThat(jdbc.queryForObject("SELECT last_completed_at IS NULL FROM translation_cleanup_lease",Boolean.class)).isTrue();
            assertThat(output.getAll()).contains("무효 데이터 정리 실패").doesNotContain("PRIVATE_CLEANUP_DETAIL");
        } finally { jdbc.execute("DROP TRIGGER translation_cleanup_test_failure"); }
        jdbc.update("UPDATE translation_cleanup_lease SET lease_until=TIMESTAMPADD(SECOND,-1,UTC_TIMESTAMP(6))");
        scheduler.recover(); assertThat(storage.entry(a.id())).isEmpty();
    }
    @Test void expiryDuringCleanupRollsBackDeletionWithoutAutomaticLeaseRenewal() {
        var a=job(); invalidate(a);
        jdbc.execute("CREATE TRIGGER translation_cleanup_test_delay BEFORE DELETE ON translation_entry FOR EACH ROW DO SLEEP(0.3)");
        try {
            var lease=store.claimCleanup(Duration.ofMillis(200),false).orElseThrow();
            assertThatThrownBy(()->store.deleteBatch(lease,2)).hasRootCauseInstanceOf(IllegalStateException.class);
            assertThat(storage.entry(a.id())).isPresent();
            assertThat(jdbc.queryForObject("SELECT last_completed_at IS NULL FROM translation_cleanup_lease",Boolean.class)).isTrue();
        } finally { jdbc.execute("DROP TRIGGER translation_cleanup_test_delay"); }
        scheduler.recover(); assertThat(storage.entry(a.id())).isEmpty();
    }
    private Job job() {
        String email=UUID.randomUUID()+"@example.test";
        jdbc.update("INSERT INTO owner(email,signup_method,password_hash,display_name,created_at,updated_at) VALUES (?,'EMAIL','hash','합성 점주',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",email);
        long owner=jdbc.queryForObject("SELECT id FROM owner WHERE email=?",Long.class,email);
        jdbc.update("INSERT INTO owner_post(owner_id,category,title,content,translation_source_version,created_at,updated_at) VALUES (?,'INFO','합성 제목','합성 본문',1,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",owner);
        long post=jdbc.queryForObject("SELECT MAX(id) FROM owner_post WHERE owner_id=?",Long.class,owner);
        var principal=new AccountPrincipal(owner,AccountRole.OWNER,null);
        var key=new TranslationKey(TranslationResourceType.OWNER_POST,post,"title",1,"en","maintenance-v1");
        return new Job(principal,key,storage.findOrCreate(principal,key).orElseThrow());
    }
    private Job secondField(Job first) {
        var key=new TranslationKey(first.key().type(),first.key().resourceId(),"content",1,"en","maintenance-v1");
        return new Job(first.principal(),key,storage.findOrCreate(first.principal(),key).orElseThrow());
    }
    private void approve(List<Job> jobs) throws Exception {
        List<Map<String,Object>> records=new ArrayList<>();
        for(var job:jobs) records.add(Map.of("resourceType",job.key().type().name(),"resourceId",job.key().resourceId(),"sourceVersion",1,
                "field",job.key().field(),"sha256",TranslationApproval.fingerprint(job.key().field().equals("title") ? "합성 제목" : "합성 본문"),"protectedValues",List.of()));
        Files.writeString(APPROVAL,JsonMapper.builder().build().writeValueAsString(Map.of("scope","APPROVED_SYNTHETIC_OR_DEMO_ONLY","evidenceReference","test-only","records",records)));
    }
    private void invalidate(Job job) { jdbc.update("UPDATE translation_entry SET status='INVALID',invalidated_at=UTC_TIMESTAMP(6) WHERE id=?",job.id()); }
    private String status(Job job) { return jdbc.queryForObject("SELECT status FROM translation_entry WHERE id=?",String.class,job.id()); }
    private void completed(Job... jobs) throws Exception { for(var job:jobs) await(()->status(job).equals("COMPLETED")); }
    private static void await(java.util.function.BooleanSupplier condition) throws Exception {
        long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        while(System.nanoTime()<until) { if(condition.getAsBoolean()) return; Thread.sleep(15); }
        throw new AssertionError("복구 검증 대기 초과");
    }
    private static Path approvalFile() { try { return Files.createTempFile("translation-maintenance-approval-",".json"); } catch(Exception error) { throw new ExceptionInInitializerError(error); } }
}
