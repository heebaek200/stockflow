package com.stockflow.stockflow.store.dto;

import com.stockflow.stockflow.store.entity.StoreOnboardingStep;
import com.stockflow.stockflow.store.enums.OnboardingStepCode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 점포 첫 설정 단계별 진행 상태 API 응답이다. */
public record StoreOnboardingResponse(long storeId, List<Step> steps) {

    /** 계약 순서의 전체 단계를 반환하고 미저장 완료 상태는 null로 표현한다. */
    public static StoreOnboardingResponse from(long storeId, List<StoreOnboardingStep> savedSteps) {
        Map<OnboardingStepCode, StoreOnboardingStep> byCode = savedSteps.stream()
                .collect(Collectors.toMap(StoreOnboardingStep::getStepCode, Function.identity()));
        List<Step> steps = Arrays.stream(OnboardingStepCode.values())
                .map(code -> {
                    StoreOnboardingStep saved = byCode.get(code);
                    OffsetDateTime completedAt = saved == null || saved.getCompletedAt() == null
                            ? null : saved.getCompletedAt().atOffset(ZoneOffset.UTC);
                    return new Step(code, completedAt);
                })
                .toList();
        return new StoreOnboardingResponse(storeId, steps);
    }

    /** 첫 설정 단계 코드와 오프셋이 포함된 최초 완료 시각이다. */
    public record Step(OnboardingStepCode stepCode, OffsetDateTime completedAt) {}
}
