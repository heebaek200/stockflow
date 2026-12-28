package com.stockflow.stockflow.recommendation.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.stockflow.stockflow.account.service.AccountService;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.recommendation.dto.*;
import com.stockflow.stockflow.recommendation.enums.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RecommendationLanguageTest {
    private final RecommendationPresentation presentation=new RecommendationPresentation(mock(AccountService.class));
    static RecommendationResponse example(long quantity,RecommendationDataSource source) {
        var settings=new ItemReorderSettingService.Settings((short)28,(short)3,null,null,ForecastBasis.DAILY_AVERAGE,
                SafetyStockBasis.DAILY_CONSUMPTION_PERCENT,new BigDecimal("0.4"),12,6);
        return new RecommendationResponse(1L,1,OffsetDateTime.parse("2026-12-28T00:00:00Z"),LocalDate.of(2027,1,2),"2027-01",quantity,
                InventoryUnit.G,source,List.of(),List.of(RecommendationWarning.AREA_ESTIMATE,RecommendationWarning.PRE_RECEIPT_SHORTAGE,RecommendationWarning.EXPIRY_RISK),
                "보존할 기본 원문",null,new RecommendationResponse.Calculation(7,new BigDecimal("31.25"),new BigDecimal("2.75"),new BigDecimal("4.5"),8,10,settings,"saved-source"))
                .withComposition(RecommendationExplanationTemplates.basic(quantity),RecommendationExplanationTemplates.VERSION);
    }
    @ParameterizedTest @ValueSource(strings={"ko","en","ja","zh-CN"})
    void rendersSavedValuesAndAllWarningsWithoutChangingOriginal(String language) {
        var original=example(42,RecommendationDataSource.AREA_REFERENCE);
        var result=presentation.localize(original,language);
        assertThat(result.localizedExplanation()).contains("42 g","31.25 g","2.75 g","4.5 g","12 g","6 g");
        assertThat(result.explanation()).isEqualTo("보존할 기본 원문");
        assertThat(result.calculation()).isSameAs(original.calculation());
        assertThat(result.warnings()).containsExactlyElementsOf(original.warnings());
        assertThat(result.explanationLanguage()).isEqualTo(language); assertThat(result.explanationFallback()).isFalse();
        String[] markers=switch(language) {
            case "ko"->new String[]{"상권","부족할","폐기"};case "en"->new String[]{"area","run out","waste"};
            case "ja"->new String[]{"商圏","不足","廃棄"};default->new String[]{"商圈","缺货","报废"}; };
        assertThat(result.localizedExplanation()).contains(markers);
    }
    @Test void keepsValidatedAiOrderAndZeroOrderMeaning() {
        var result=example(0,RecommendationDataSource.STORE_HISTORY);
        var parts=List.of(RecommendationExplanationPart.RESULT,RecommendationExplanationPart.SAFETY_STOCK,RecommendationExplanationPart.SOURCE,
                RecommendationExplanationPart.AVAILABLE_STOCK,RecommendationExplanationPart.DEMAND);
        var localized=presentation.localize(result.withComposition(parts,"v1"),"en");
        assertThat(localized.localizedExplanation()).startsWith("No additional order").contains("actual consumption history");
        assertThat(localized.localizedExplanation().indexOf("Safety stock")).isLessThan(localized.localizedExplanation().indexOf("Calculated from"));
        assertThat(localized.localizedExplanation()).doesNotContain("minimum order");
    }
    @Test void legacyMissingVersionsAndInvalidPartsFallBackWithoutInventingLanguageOrComposition() {
        var source=example(42,RecommendationDataSource.STORE_HISTORY).withAiExplanation("저장된 AI 원문");
        for(var result:List.of(source.withComposition(null,null),source.withComposition(source.explanationParts(),"unknown"),
                source.withComposition(List.of(RecommendationExplanationPart.RESULT),"v1"))) {
            var localized=presentation.localize(result,"ja");
            assertThat(localized.localizedExplanation()).isEqualTo("저장된 AI 원문");
            assertThat(localized.explanationLanguage()).isNull(); assertThat(localized.explanationFallback()).isTrue();
        }
    }
}
