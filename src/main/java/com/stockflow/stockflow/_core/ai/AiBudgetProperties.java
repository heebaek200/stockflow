package com.stockflow.stockflow._core.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** 같은 Gemini 프로젝트를 사용하는 모든 서버에 동일한 설정을 적용한다. */
@ConfigurationProperties("stockflow.ai.budget")
public record AiBudgetProperties(
        String projectId,
        @DefaultValue("15") int projectRpm,
        @DefaultValue("500") int projectRpd,
        @DefaultValue("250000") int projectInputTpm,
        @DefaultValue("10") int translationRpm,
        @DefaultValue("400") int translationRpd,
        @DefaultValue("200000") int translationInputTpm,
        @DefaultValue("5") int recommendationRpm,
        @DefaultValue("100") int recommendationRpd,
        @DefaultValue("50000") int recommendationInputTpm) {

    public AiBudgetProperties {
        if (projectId == null || !projectId.matches("[a-zA-Z0-9][a-zA-Z0-9._-]{0,127}")) {
            throw new IllegalArgumentException("AI 활성화 시 GEMINI_PROJECT_ID 설정이 필요합니다.");
        }
        check(projectRpm, translationRpm, recommendationRpm);
        check(projectRpd, translationRpd, recommendationRpd);
        check(projectInputTpm, translationInputTpm, recommendationInputTpm);
    }

    private static void check(int project, int translation, int recommendation) {
        if (project <= 0 || translation <= 0 || recommendation <= 0
                || (long) translation + recommendation > project) {
            throw new IllegalArgumentException("AI 공유 한도와 기능별 배분 설정이 올바르지 않습니다.");
        }
    }
}
