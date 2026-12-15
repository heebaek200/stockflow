package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.inventory.enums.ItemKind;
import com.stockflow.stockflow.recommendation.entity.AreaUsageReference;
import com.stockflow.stockflow.recommendation.repository.AreaUsageReferenceRepository;
import com.stockflow.stockflow.store.entity.Store;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** 매장 이력 우선순위와 상권 조회에 전달되는 조건을 확인한다. */
class RecommendationAreaLookupTest {
    private final AreaUsageReferenceRepository references = mock(AreaUsageReferenceRepository.class);
    private final RecommendationAreaLookup lookup = new RecommendationAreaLookup(references);
    private final Store store = Store.create(null, "테스트 매장", "AREA", "TIER_MID", "MEDIUM_STANDARD");

    @Test
    void skipsAreaQueryAtBothThresholdsEvenWithZeroConsumption() {
        // 마감으로 확인된 0도 관측 일수에 포함한다.
        assertThat(lookup.findCandidates(data(10, 7), "BEAN_ESPRESSO", null)).isEmpty();
        verifyNoInteractions(references);
    }

    @ParameterizedTest
    @CsvSource({"9,7", "10,6", "0,0"})
    void queriesExactStoreAndItemConditionsWhenEitherThresholdIsMissed(long receipts, int days) {
        AreaUsageReference first = mock(AreaUsageReference.class);
        AreaUsageReference second = mock(AreaUsageReference.class);
        when(references.findComparableReferences("AREA", "TIER_MID", "MEDIUM_STANDARD",
                "BEAN_ESPRESSO", InventoryUnit.G, null)).thenReturn(List.of(first, second));
        assertThat(lookup.findCandidates(data(receipts, days), "BEAN_ESPRESSO", null))
                .containsExactly(first, second);
        verify(references).findComparableReferences("AREA", "TIER_MID", "MEDIUM_STANDARD",
                "BEAN_ESPRESSO", InventoryUnit.G, null);
    }

    /** 지정 ID가 Repository까지 전달되는지 확인해 전체 조회로 돌아가는 회귀를 막는다. */
    @Test
    void forwardsConfiguredReferenceIdToRepository() {
        lookup.findCandidates(data(0, 0), "BEAN_ESPRESSO", 42L);
        verify(references).findComparableReferences("AREA", "TIER_MID", "MEDIUM_STANDARD",
                "BEAN_ESPRESSO", InventoryUnit.G, 42L);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  "})
    void doesNotInferTheComparisonKeyFromTheItemName(String key) {
        assertThat(lookup.findCandidates(data(0, 0), key, null)).isEmpty();
        verifyNoInteractions(references);
    }

    @ParameterizedTest
    @CsvSource({",MID,MEDIUM", "AREA,' ',MEDIUM", "AREA,MID,"})
    void skipsTheQueryForIncompleteStoreProfiles(String area, String sales, String size) {
        store.updateBasicInfo("테스트 매장", area, sales, size);
        assertThat(lookup.findCandidates(data(0, 0), "BEAN_ESPRESSO", null)).isEmpty();
        verifyNoInteractions(references);
    }

    private RecommendationInputs.Data data(long receipts, int days) {
        Item item = Item.create(store, "원두", InventoryUnit.G, ItemKind.INGREDIENT, null, null, null);
        NavigableMap<LocalDate, BigDecimal> samples = new TreeMap<>();
        for (int i = 0; i < days; i++) {
            samples.put(LocalDate.of(2026, 11, 1).plusDays(i), BigDecimal.ZERO);
        }
        return new RecommendationInputs.Data(item, StockBalance.open(item), null, receipts, samples, List.of());
    }
}
