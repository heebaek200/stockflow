package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.recommendation.entity.AreaUsageReference;
import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService.Settings;
import com.stockflow.stockflow.recommendation.service.RecommendationExecutionService.CalculationBasis;
import com.stockflow.stockflow.recommendation.service.RecommendationExecutionService.Rules;
import com.stockflow.stockflow.recommendation.service.RecommendationSettings.ItemMapping;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;

/** 추천 요청별로 서버에 등록된 산정 기준을 제공한다. */
@RequiredArgsConstructor
final class RecommendationRules implements Rules {

    private final RecommendationSettings configuration;
    private final long storeId;
    private final long itemId;

    // 현재 추천 요청에서 조회한 품목 대응 설정을 보관한다.
    private Optional<ItemMapping> cachedMapping;

    /**
     * 상권 자료가 필요한 경우에만 설정 목록을 최초 한 번 탐색한다.
     * 대응 정보가 없는 경우에도 빈 조회 결과를 재사용한다.
     */
    private Optional<ItemMapping> mapping() {

        if (cachedMapping == null) {
            cachedMapping = configuration.findMapping(storeId, itemId);
        }

        return cachedMapping;
    }

    /** 서버에 등록한 한국 공휴일과 대체공휴일을 반환한다. */
    @Override
    public Set<LocalDate> publicHolidays(
            LocalDate today,
            LocalDate expectedReceiptOn,
            Settings settings) {

        return configuration.publicHolidays();
    }

    /** 현재 점포와 품목에 연결된 상권 비교 키를 반환한다. */
    @Override
    public String itemKey(long storeId, long itemId) {

        // 다른 점포나 품목의 대응 설정을 사용하지 않는다.
        if (this.storeId != storeId || this.itemId != itemId) {
            throw new IllegalArgumentException(
                    "추천 대상 점포 또는 품목이 일치하지 않습니다.");
        }

        // 최초 조회한 대응 설정에서 비교 품목 키를 가져온다.
        return mapping()
                .map(ItemMapping::itemKey)
                .orElse(null);
    }

    /** 서버 설정에 등록된 상권 참고 자료 ID를 반환한다. */
    @Override
    public Optional<Long> configuredReferenceId() {
        // 최초 조회한 대응 설정에서 상권 자료 ID를 재사용한다.
        return mapping().map(ItemMapping::referenceId);
    }

    /** 서버에서 지정한 참고 자료 ID를 반환한다. */
    @Override
    public long selectReference(List<AreaUsageReference> candidates) {
        return configuredReferenceId()
                .orElseThrow(() -> new IllegalStateException(
                        "상권 참고 자료가 지정되지 않았습니다."));
    }

    /** 입고 전 소비 기간과 커버 기간의 전체 예상 소비량을 결정한다. */
    @Override
    public CalculationBasis calculationBasis(
            LocalDate today,
            LocalDate expectedReceiptOn,
            Settings settings,
            Function<LocalDate, Value> dailyDemand) {

        return RecommendationCalculationBasis.create(
                today,
                expectedReceiptOn,
                settings,
                dailyDemand);
    }
}