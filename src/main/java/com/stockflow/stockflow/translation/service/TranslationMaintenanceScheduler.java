package com.stockflow.stockflow.translation.service;

import com.stockflow.stockflow.translation.config.*;
import com.stockflow.stockflow.translation.dto.TranslationRequest.Target;
import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** 기존 Spring 스케줄러를 재사용한다. 복구 전후 모든 전송은 기존 실행기의 권한·승인·공유 예산을 통과한다. */
@Service
@ConditionalOnProperty(prefix="stockflow.translation",name="enabled",havingValue="true")
@EnableConfigurationProperties(TranslationScheduleSettings.class)
public class TranslationMaintenanceScheduler {
    private final TranslationScheduleSettings schedule;
    private final TranslationSettings settings;
    private final TranslationMaintenanceStore store;
    private final TranslationSourceReader reader;
    private final TranslationWorker worker;
    // 제외된 후보가 앞 묶음을 점유해도 뒤의 작업을 순회한다. 재시작 시에는 처음부터 확인한다.
    private final java.util.concurrent.atomic.AtomicLong recoveryCursor=new java.util.concurrent.atomic.AtomicLong();
    public TranslationMaintenanceScheduler(TranslationScheduleSettings schedule,TranslationSettings settings,
            TranslationMaintenanceStore store,TranslationSourceReader reader,TranslationWorker worker) {
        schedule.validate(); this.schedule=schedule; this.settings=settings; this.store=store; this.reader=reader; this.worker=worker;
    }
    @Scheduled(cron="${stockflow.translation.schedule.recovery-cron}",zone="Asia/Seoul")
    public void recover() {
        try {
            if(worker.available()) {
                store.finishExhausted(settings.policyVersion(),settings.maxAttempts());
                var groups=new LinkedHashMap<List<Object>,List<TranslationMaintenanceStore.Candidate>>();
                var candidates=store.recoverable(settings.policyVersion(),settings.maxAttempts(),schedule.recoveryBatchSize(),recoveryCursor.get());
                if(candidates.isEmpty()) candidates=store.recoverable(settings.policyVersion(),settings.maxAttempts(),schedule.recoveryBatchSize(),0);
                recoveryCursor.set(candidates.isEmpty() ? 0 : candidates.getLast().id());
                for(var candidate:candidates) {
                    groups.computeIfAbsent(List.of(candidate.principal(),candidate.key().language()),ignored->new ArrayList<>()).add(candidate);
                }
                for(var group:groups.values()) {
                    var principal=group.getFirst().principal();
                    List<Target> targets=new ArrayList<>();
                    for(var candidate:group) {
                        try {
                            var target=reader.targetFor(candidate.key());
                            reader.read(principal,List.of(target)); targets.add(target);
                        } catch(RuntimeException denied) { log("복구 대상 제외",denied); }
                    }
                    if(!targets.isEmpty()) worker.submit(principal,reader.read(principal,targets),targets,group.getFirst().key().language());
                }
            }
        } catch(RuntimeException failure) { log("작업 복구 실패",failure); }
        // 일일 실행 시각에 서버가 중단되어 있던 경우에도 다음 복구 틱에서 보충한다.
        try {
            var now=store.databaseNow().plusHours(9);
            var daily=org.springframework.scheduling.support.CronExpression.parse(schedule.cleanupCron())
                    .next(now.toLocalDate().atStartOfDay().minusNanos(1));
            cleanup(now.isBefore(daily));
        } catch(RuntimeException failure) { log("정리 복구 확인 실패",failure); }
    }
    @Scheduled(cron="${stockflow.translation.schedule.cleanup-cron}",zone="Asia/Seoul")
    public void cleanupDaily() { cleanup(false); }
    private void cleanup(boolean recoveryOnly) {
        try {
            long overdue=store.overdueCount();
            if(overdue>0) LoggerFactory.getLogger(getClass()).warn("번역 무효 데이터 정리 기한 초과 count={}",overdue);
            var lease=store.claimCleanup(schedule.cleanupLeaseDuration(),recoveryOnly);
            if(lease.isEmpty()) return;
            while(true) {
                var batch=store.deleteBatch(lease.get(),schedule.cleanupBatchSize());
                if(batch.completed()) return;
                if(!batch.owned()) { LoggerFactory.getLogger(getClass()).warn("번역 정리 중단 code=LEASE_LOST"); return; }
            }
        } catch(RuntimeException failure) { log("무효 데이터 정리 실패",failure); }
    }
    private void log(String action,RuntimeException failure) {
        LoggerFactory.getLogger(getClass()).warn("번역 {} errorType={}",action,failure.getClass().getSimpleName());
    }
}
