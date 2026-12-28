package com.stockflow.stockflow.translation.provider;

import java.util.*;

/** 공급자 대역도 같은 전송 승인·시도 기록 계약을 사용한다. */
public interface TranslationProvider {
    record Item(String key,String field,String text,List<String> protectedValues) {}
    record Failure(String code,boolean retryable) {}
    record Result(Map<String,String> translations,Set<String> invalidKeys,Failure failure) {}
    interface AttemptGuard { void beforeAttempt(); void beforeSend(); }
    Result translate(String language,List<Item> items,AttemptGuard guard);
}
