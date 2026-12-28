package com.stockflow.stockflow.translation;

import static org.assertj.core.api.Assertions.*;
import com.stockflow.stockflow.translation.config.TranslationConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.convert.ApplicationConversionService;

class TranslationSettingsTest {
    private final ApplicationContextRunner context=new ApplicationContextRunner()
            .withInitializer(app -> app.getBeanFactory().setConversionService(new ApplicationConversionService()))
            .withUserConfiguration(TranslationConfiguration.class).withPropertyValues("stockflow.ai.enabled=false","stockflow.ai.timeout=1s");
    @Test void disabledNeedsNoOperationalDefaults() {
        context.run(app -> assertThat(app).hasNotFailed().doesNotHaveBean("translationExecutor"));
    }
    @Test void enabledRequiresExplicitSettingsAndSufficientLease() {
        context.withPropertyValues("stockflow.translation.enabled=true")
                .run(app -> assertThat(app.getStartupFailure()).hasStackTraceContaining("번역 활성화"));
        context.withPropertyValues("stockflow.translation.enabled=true","stockflow.translation.policy-version=test-policy",
                "stockflow.translation.approval-file=test-only.json","stockflow.translation.max-batch-items=20",
                "stockflow.translation.max-attempts=2","stockflow.translation.retry-backoff=10ms",
                "stockflow.translation.workers=1","stockflow.translation.project-id=test-only","stockflow.translation.lease-duration=1s")
                .run(app -> assertThat(app.getStartupFailure()).hasStackTraceContaining("번역 임대"));
    }
}
