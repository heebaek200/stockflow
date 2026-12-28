package com.stockflow.stockflow.translation.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 운영 수치는 승인 전 기본값을 만들지 않는다. 활성화할 때 모든 실행 설정을 제공한다. */
@ConfigurationProperties("stockflow.translation")
public record TranslationSettings(boolean enabled,String policyVersion,String approvalFile,Integer maxBatchItems,
        Integer maxAttempts,Duration retryBackoff,Duration leaseDuration,Integer workers,String projectId) {
    public TranslationSettings {
        if(enabled && (policyVersion==null || policyVersion.isBlank() || policyVersion.length()>32
                || approvalFile==null || approvalFile.isBlank() || maxBatchItems==null || maxBatchItems<=0
                || maxAttempts==null || maxAttempts<=0 || retryBackoff==null || retryBackoff.isNegative()
                || leaseDuration==null || leaseDuration.isNegative() || leaseDuration.isZero()
                || workers==null || workers<=0 || projectId==null || !projectId.matches("[a-zA-Z0-9][a-zA-Z0-9._-]{0,127}"))) {
            throw new IllegalArgumentException("번역 활성화 시 정책 버전·승인 파일·배치·재시도·임대·실행 수·프로젝트 설정이 필요합니다.");
        }
    }
}
