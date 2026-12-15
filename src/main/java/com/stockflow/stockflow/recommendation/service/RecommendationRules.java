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

/** 추천 요청별로 서버에 등록된 산정 기준을 제공한다. */
record RecommendationRules(
        RecommendationSettings configuration,
        long storeId,
        long itemId
) implements Rules {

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

        return configuration.findMapping(storeId, itemId)
                .map(ItemMapping::itemKey)
                .orElse(null);
    }

    /** 서버 설정에 등록된 상권 참고 자료 ID를 반환한다. */
    @Override
    public Optional<Long> configuredReferenceId() {
        return configuration.findMapping(storeId, itemId)
                .map(ItemMapping::referenceId);
    }

    /** 여러 상권 자료 중 서버에서 지정한 자료만 선택한다. */
    @Override
    public long selectReference(
            List<AreaUsageReference> candidates) {

        long referenceId = configuredReferenceId()
                .orElseThrow(() -> new IllegalStateException(
                        "상권 참고 자료가 지정되지 않았습니다."));

        // 지역·매출·규모·품목·단위 검사를 통과한 후보만 허용한다.
        return candidates.stream()
                .map(AreaUsageReference::getId)
                .filter(id -> id == referenceId)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "지정한 상권 자료가 비교 조건에 맞지 않습니다."));
    }

    /** 기존 계산 모듈에서 입고 전 소비 기간과 일평균을 결정한다. */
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