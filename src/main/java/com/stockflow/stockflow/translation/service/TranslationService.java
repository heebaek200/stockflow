package com.stockflow.stockflow.translation.service;

import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.translation.config.TranslationSettings;
import com.stockflow.stockflow.translation.dto.*;
import com.stockflow.stockflow.translation.dto.TranslationResponse.Item;
import com.stockflow.stockflow.translation.service.TranslationSourceReader.Source;
import java.util.*;
import org.springframework.stereotype.Service;

/** 상태 응답과 작업 접수를 분리한다. 이 계층에는 외부 호출을 포함한 DB 트랜잭션이 없다. */
@Service
public class TranslationService {
    private final TranslationSettings settings;
    private final TranslationSourceReader reader;
    private final TranslationApproval approval;
    private final TranslationStorage storage;
    private final TranslationWorker worker;
    public TranslationService(TranslationSettings settings,TranslationSourceReader reader,TranslationApproval approval,TranslationStorage storage,TranslationWorker worker) {
        this.settings=settings; this.reader=reader; this.approval=approval; this.storage=storage; this.worker=worker;
    }
    public TranslationResponse request(AccountPrincipal p,TranslationRequest request) {
        var sources=reader.read(p,request.targets()); // 일부 항목을 접수하기 전 전체 권한·버전을 검사한다.
        List<Item> response=new ArrayList<>(); Map<TranslationKey,Source> pending=new LinkedHashMap<>();
        for(var source:sources) {
            var key=settings.policyVersion()==null || settings.policyVersion().isBlank() ? null : source.key(request.targetLanguage(),settings.policyVersion());
            var entry=key==null ? Optional.<TranslationStorage.Entry>empty() : storage.state(p,key);
            if(entry.isPresent() && entry.get().status().equals("COMPLETED")) { response.add(item(entry.get())); continue; }
            String unavailable=approval.protectedValues(source).isEmpty() ? "TRANSMISSION_NOT_APPROVED" : !worker.available() ? "PROVIDER_UNAVAILABLE" : null;
            if(unavailable!=null) {
                response.add(new Item(source.target().type(),source.target().id(),source.field(),source.target().version(),request.targetLanguage(),null,"UNAVAILABLE",null,unavailable));
                continue;
            }
            if(key==null) throw new BusinessException(ErrorCode.INTERNAL_ERROR);
            storage.findOrCreate(p,key).orElseThrow(() -> new BusinessException(ErrorCode.CONFLICT));
            storage.prepareRetry(p,key,settings.maxAttempts());
            var state=storage.state(p,key).orElseThrow(() -> new BusinessException(ErrorCode.CONFLICT));
            if(state.status().equals("INVALID")) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
            response.add(item(state));
            if(state.status().equals("PENDING") || state.status().equals("PROCESSING")) pending.put(key,source);
        }
        if(!pending.isEmpty()) worker.submit(p,List.copyOf(pending.values()),request.targets(),request.targetLanguage());
        return new TranslationResponse(List.copyOf(response));
    }
    public Item get(AccountPrincipal p,long id) {
        var entry=storage.entry(id).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        try { reader.read(p,List.of(reader.targetFor(entry.key()))); }
        catch(BusinessException error) { if(error.code()==ErrorCode.CONFLICT) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND); throw error; }
        var state=storage.state(p,entry.key()).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if(state.status().equals("INVALID")) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        return item(state);
    }
    private static Item item(TranslationStorage.Entry entry) {
        var key=entry.key(); String code=entry.failure();
        if(code!=null && !Set.of("TRANSMISSION_NOT_APPROVED","QUOTA_LIMITED","PROVIDER_UNAVAILABLE","INVALID_RESPONSE").contains(code)) code="PROVIDER_UNAVAILABLE";
        return new Item(key.type(),key.resourceId(),key.field(),key.sourceVersion(),key.language(),entry.id(),
                "TRANSMISSION_NOT_APPROVED".equals(code) ? "UNAVAILABLE" : entry.status(),
                entry.status().equals("COMPLETED") ? entry.text() : null,code);
    }
}
