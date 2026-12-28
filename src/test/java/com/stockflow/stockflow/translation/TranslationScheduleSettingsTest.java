package com.stockflow.stockflow.translation;

import static org.assertj.core.api.Assertions.*;
import com.stockflow.stockflow.translation.config.TranslationScheduleSettings;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class TranslationScheduleSettingsTest {
    @Test void operationalSettingsAreRequiredAndCleanupRunsOnceDaily() {
        assertThatThrownBy(()->new TranslationScheduleSettings(null,null,null,null,null).validate()).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(()->new TranslationScheduleSettings("0 * * * * *","0 * * * * *",20,2,Duration.ofSeconds(5)).validate()).isInstanceOf(IllegalArgumentException.class);
        assertThatCode(()->new TranslationScheduleSettings("0 * * * * *","0 0 3 * * *",20,2,Duration.ofSeconds(5)).validate()).doesNotThrowAnyException();
    }
}
