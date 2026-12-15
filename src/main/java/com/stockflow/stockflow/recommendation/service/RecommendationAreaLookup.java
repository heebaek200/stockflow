package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.recommendation.entity.AreaUsageReference;
import com.stockflow.stockflow.recommendation.repository.AreaUsageReferenceRepository;
import com.stockflow.stockflow.store.entity.Store;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 매장 자체 소비 이력이 부족할 때 비교 가능한 상권 자료를 조회한다. */
@Component
@RequiredArgsConstructor
class RecommendationAreaLookup {

    private final AreaUsageReferenceRepository references;

    /**
     * 추천 대상 점포와 품목의 조건에 일치하는 상권 비교 후보를 반환한다.
     * itemKey는 품목 대응 관계에 따라 결정된 비교 품목 키를 전달받는다.
     */
    List<AreaUsageReference> findCandidates(
            RecommendationInputs.Data data,
            String itemKey,
            Long referenceId) {

        // 매장 자체 이력이 충분하면 상권 자료를 조회할 필요가 없다.
        if (data.hasStoreHistory()) {
            return List.of();
        }

        // 권한 및 품목 소속 검사가 완료된 현재고에서 대상 점포를 가져온다.
        Store store = data.balance().getStore();

        // 지역·매출 수준·매장 규모 중 하나라도 없으면 비교할 수 없다.
        if (isBlank(store.getAreaCode())
                || isBlank(store.getSalesBand())
                || isBlank(store.getSizeBand())) {
            return List.of();
        }

        // 대응하는 상권 품목 키가 없으면 다른 품목의 소비량을 사용하지 않는다.
        if (isBlank(itemKey)) {
            return List.of();
        }

        // 점포 조건과 품목 키, 실제 등록된 기준 단위가 모두 일치해야 한다.
        // G, ML, EA 사이의 임의 단위 환산은 수행하지 않는다.
        return references.findComparableReferences(
                store.getAreaCode(),
                store.getSalesBand(),
                store.getSizeBand(),
                itemKey,
                data.item().getBaseUnit(),
                referenceId);
    }

    /** 설정이 없거나 공백만 입력된 비교 조건을 확인한다. */
    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}