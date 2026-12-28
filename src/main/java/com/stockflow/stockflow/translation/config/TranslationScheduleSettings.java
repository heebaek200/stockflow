package com.stockflow.stockflow.translation.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.scheduling.support.CronExpression;

/** 운영 주기와 묶음 크기는 기본값 없이 활성화 시 명시한다. */
@ConfigurationProperties("stockflow.translation.schedule")
public record TranslationScheduleSettings(String recoveryCron,String cleanupCron,Integer recoveryBatchSize,
        Integer cleanupBatchSize,Duration cleanupLeaseDuration) {
    public void validate() {
        if(recoveryCron==null || !CronExpression.isValidExpression(recoveryCron)
                || cleanupCron==null || !cleanupCron.matches("\\d+ \\d+ \\d+ \\* \\* \\*") || !CronExpression.isValidExpression(cleanupCron)
                || recoveryBatchSize==null || recoveryBatchSize<=0 || cleanupBatchSize==null || cleanupBatchSize<=0
                || cleanupLeaseDuration==null || cleanupLeaseDuration.isNegative() || cleanupLeaseDuration.toNanos()/1000<=0) {
            throw new IllegalArgumentException("번역 복구 주기·일 1회 정리 시각·처리 묶음·정리 임대를 명시해야 합니다.");
        }
    }
}
