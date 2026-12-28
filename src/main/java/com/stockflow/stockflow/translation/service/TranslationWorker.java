package com.stockflow.stockflow.translation.service;

import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.translation.config.TranslationSettings;
import com.stockflow.stockflow.translation.dto.*;
import com.stockflow.stockflow.translation.provider.*;
import com.stockflow.stockflow.translation.service.TranslationSourceReader.Source;
import java.util.*;
import java.util.concurrent.Executor;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

/** 요청으로 접수된 작업과 유한 재시도만 실행한다. DB 스캔·장애 복구·정리 스케줄러는 포함하지 않는다. */
@Component
public class TranslationWorker {
    private record Work(Source source,TranslationStorage.Lease lease,TranslationProvider.Item item) {}
    private final TranslationSettings settings;
    private final TranslationSourceReader reader;
    private final TranslationApproval approval;
    private final TranslationStorage storage;
    private final TranslationLocks locks;
    private final ObjectProvider<TranslationProvider> providers;
    private final ObjectProvider<Executor> executors;
    public TranslationWorker(TranslationSettings settings,TranslationSourceReader reader,TranslationApproval approval,
            TranslationStorage storage,TranslationLocks locks,ObjectProvider<TranslationProvider> providers,
            @Qualifier("translationExecutor") ObjectProvider<Executor> executors) {
        this.settings=settings; this.reader=reader; this.approval=approval; this.storage=storage; this.locks=locks; this.providers=providers; this.executors=executors;
    }
    public boolean available() { return settings.enabled() && providers.getIfAvailable()!=null && executors.getIfAvailable()!=null; }
    public void submit(AccountPrincipal principal,List<Source> sources,List<TranslationRequest.Target> targets,String language) {
        executors.getObject().execute(() -> {
            try {
                for(int start=0;start<sources.size();start+=settings.maxBatchItems()) {
                    run(principal,sources.subList(start,Math.min(sources.size(),start+settings.maxBatchItems())),targets,language);
                }
            } catch(RuntimeException error) { LoggerFactory.getLogger(getClass()).warn("번역 실행 중단 type={}",error.getClass().getSimpleName()); }
        });
    }
    private void run(AccountPrincipal p,List<Source> initial,List<TranslationRequest.Target> targets,String language) {
        List<Source> remaining=new ArrayList<>(initial);
        for(int attempt=0;attempt<settings.maxAttempts() && !remaining.isEmpty();attempt++) {
            List<Work> work=new ArrayList<>(); List<Source> retry=new ArrayList<>();
            try {
                reader.read(p,targets); // 혼합 요청 전체의 현재 권한을 먼저 확인한다.
                for(var source:remaining) {
                    var key=source.key(language,settings.policyVersion());
                    storage.prepareRetry(p,key,settings.maxAttempts());
                    var state=storage.state(p,key);
                    if(state.isEmpty() || state.get().attempts()>=settings.maxAttempts()) continue;
                    var lease=storage.claim(p,key,settings.leaseDuration());
                    if(lease.isEmpty()) continue;
                    boolean acquired;
                    try { acquired=locks.acquire(key,lease.get().owner()); }
                    catch(RuntimeException unavailable) { acquired=false; }
                    if(!acquired) {
                        fail(p,lease.get(),"PROVIDER_UNAVAILABLE",true);
                        retry.add(source); continue;
                    }
                    var protectedValues=approval.protectedValues(source);
                    if(protectedValues.isEmpty()) {
                        fail(p,lease.get(),"TRANSMISSION_NOT_APPROVED",false); locks.release(key,lease.get().owner()); continue;
                    }
                    work.add(new Work(source,lease.get(),new TranslationProvider.Item("i"+work.size(),source.field(),source.text(),protectedValues.get())));
                }
                if(!work.isEmpty()) {
                    var ordered=new ArrayList<>(work);
                    ordered.sort(Comparator.comparing((Work w)->w.source().target(),TranslationSourceReader.ORDER).thenComparing(w->w.source().field()));
                    var leases=ordered.stream().map(Work::lease).toList();
                    var guard=new TranslationProvider.AttemptGuard() {
                        public void beforeAttempt() { verify(p,targets,work,language); storage.recordAttempts(p,leases,settings.maxAttempts()); }
                        public void beforeSend() { verify(p,targets,work,language); storage.confirmAll(p,leases); }
                    };
                    var result=providers.getObject().translate(language,work.stream().map(Work::item).toList(),guard);
                    for(var item:work) {
                        String text=result.translations().get(item.item().key());
                        if(text!=null) storage.complete(p,item.lease(),text);
                        else {
                            var failure=result.failure()==null ? new TranslationProvider.Failure("INVALID_RESPONSE",true) : result.failure();
                            fail(p,item.lease(),failure.code(),failure.retryable() || failure.code().equals("QUOTA_LIMITED"));
                            if(failure.retryable()) retry.add(item.source());
                        }
                    }
                }
            } catch(RuntimeException failure) {
                for(var item:work) {
                    try { fail(p,item.lease(),"PROVIDER_UNAVAILABLE",false); } catch(RuntimeException ignored) { /* 변경·권한 회수된 결과는 저장하지 않는다. */ }
                }
                return;
            } finally { for(var item:work) locks.release(item.lease().key(),item.lease().owner()); }
            remaining=retry;
            if(!remaining.isEmpty() && attempt+1<settings.maxAttempts()) {
                try { Thread.sleep(settings.retryBackoff().toMillis()); }
                catch(InterruptedException interrupted) { Thread.currentThread().interrupt(); return; }
            }
        }
    }
    private void verify(AccountPrincipal p,List<TranslationRequest.Target> targets,List<Work> work,String language) {
        Map<TranslationKey,Source> current=new HashMap<>();
        for(var source:reader.read(p,targets)) current.put(source.key(language,settings.policyVersion()),source);
        for(var item:work) {
            Source source=current.get(item.lease().key());
            if(source==null || !source.text().equals(item.source().text()) || approval.protectedValues(source).isEmpty()) throw new TranslationSendDenied("TRANSMISSION_NOT_APPROVED");
            if(!locks.owns(item.lease().key(),item.lease().owner())) throw new TranslationSendDenied("PROVIDER_UNAVAILABLE");
        }
    }
    private void fail(AccountPrincipal p,TranslationStorage.Lease lease,String code,boolean retry) {
        storage.fail(p,lease,code,retry ? settings.retryBackoff() : null);
    }
}
