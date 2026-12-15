package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow.recommendation.service.RecommendationSettings.ItemMapping;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** 상권 설정은 요청 안에서만 재사용하고 다음 요청에서는 다시 확인한다. */
class RecommendationRulesTest {
    private final RecommendationSettings settings = mock(RecommendationSettings.class);

    @Test
    void readsKeyAndIdOnceRegardlessOfAccessOrder() {
        when(settings.findMapping(1, 2)).thenReturn(Optional.of(new ItemMapping(1, 2, "BEAN", 3)));
        RecommendationRules rules = new RecommendationRules(settings, 1, 2);
        verifyNoInteractions(settings);
        assertThat(rules.configuredReferenceId()).contains(3L);
        assertThat(rules.itemKey(1, 2)).isEqualTo("BEAN");
        assertThat(rules.configuredReferenceId()).contains(3L);
        verify(settings).findMapping(1, 2);
    }

    @Test
    void remembersMissingMappingOnlyForCurrentRequest() {
        when(settings.findMapping(1, 2)).thenReturn(Optional.empty())
                .thenReturn(Optional.of(new ItemMapping(1, 2, "BEAN", 3)));
        RecommendationRules first = new RecommendationRules(settings, 1, 2);
        assertThat(first.itemKey(1, 2)).isNull();
        assertThat(first.configuredReferenceId()).isEmpty();
        verify(settings).findMapping(1, 2);
        RecommendationRules next = new RecommendationRules(settings, 1, 2);
        assertThat(next.itemKey(1, 2)).isEqualTo("BEAN");
    }

    @Test
    void refusesAnotherStoreOrItemEvenAfterLoading() {
        when(settings.findMapping(1, 2)).thenReturn(Optional.of(new ItemMapping(1, 2, "BEAN", 3)));
        RecommendationRules rules = new RecommendationRules(settings, 1, 2);
        assertThat(rules.itemKey(1, 2)).isEqualTo("BEAN");
        assertThatThrownBy(() -> rules.itemKey(9, 2)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rules.itemKey(1, 9)).isInstanceOf(IllegalArgumentException.class);
        verify(settings).findMapping(1, 2);
    }
}
