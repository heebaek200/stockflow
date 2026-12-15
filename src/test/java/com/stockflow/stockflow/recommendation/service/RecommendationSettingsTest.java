package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockflow.stockflow.recommendation.service.RecommendationSettings.ItemMapping;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/** 공용 YAML을 변경하지 않고 실제 Spring 설정 바인딩과 점포별 대응 범위를 확인한다. */
class RecommendationSettingsTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(TestConfiguration.class);

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(RecommendationSettings.class)
    static class TestConfiguration {}

    @Test
    void bindsHolidaysAndFindsOnlyTheRequestedStoreAndItem() {
        context.withPropertyValues(
                "stockflow.recommendation.public-holidays[0]=2027-01-01",
                "stockflow.recommendation.item-mappings[0].store-id=11",
                "stockflow.recommendation.item-mappings[0].item-id=22",
                "stockflow.recommendation.item-mappings[0].item-key=BEAN_ESPRESSO",
                "stockflow.recommendation.item-mappings[0].reference-id=33")
                .run(application -> {
                    RecommendationSettings settings = application.getBean(RecommendationSettings.class);
                    assertThat(settings.publicHolidays()).containsExactly(LocalDate.of(2027, 1, 1));
                    assertThat(settings.findMapping(11, 22))
                            .contains(new ItemMapping(11, 22, "BEAN_ESPRESSO", 33));
                    assertThat(settings.findMapping(12, 22)).isEmpty();
                    assertThat(settings.findMapping(11, 23)).isEmpty();
                });
    }

    @Test
    void missingConfigurationDoesNotInventAnAreaMapping() {
        context.run(application -> {
            RecommendationSettings settings = application.getBean(RecommendationSettings.class);
            assertThat(settings.findMapping(1, 2)).isEmpty();
            assertThat(settings.publicHolidays()).isEmpty();
        });
    }

    @Test
    void rejectsTwoReferencesForTheSameStoreAndItem() {
        List<ItemMapping> duplicates = List.of(new ItemMapping(1, 2, "BEAN", 3),
                new ItemMapping(1, 2, "BEAN", 4));
        assertThatThrownBy(() -> new RecommendationSettings(null, duplicates))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("중복");
    }

    @Test
    void rejectsInvalidIdentifiersAndInvalidKeys() {
        assertThatThrownBy(() -> new ItemMapping(0, 2, "BEAN", 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ItemMapping(1, -1, "BEAN", 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ItemMapping(1, 2, "BEAN", 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ItemMapping(1, 2, " ", 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ItemMapping(1, 2, "A".repeat(151), 3))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
