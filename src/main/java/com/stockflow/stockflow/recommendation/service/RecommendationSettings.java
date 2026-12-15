package com.stockflow.stockflow.recommendation.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 발주 추천에 사용하는 서버 설정을 관리한다.
 * 한국 공휴일과 점포별 상권 비교 품목의 대응 관계를 보관한다.
 */
@ConfigurationProperties("stockflow.recommendation")
public record RecommendationSettings(
        Set<LocalDate> publicHolidays,
        List<ItemMapping> itemMappings
) {

    /**
     * 설정이 없는 경우 빈 컬렉션으로 초기화한다.
     * 설정을 읽은 이후 외부에서 변경할 수 없도록 보호한다.
     */
    public RecommendationSettings {

        // 한국 공휴일과 대체공휴일을 중복 없이 관리한다.
        publicHolidays = publicHolidays == null
                ? Set.of()
                : Set.copyOf(publicHolidays);

        // 상권 품목 대응 정보가 없는 경우 빈 목록을 사용한다.
        itemMappings = itemMappings == null
                ? List.of()
                : List.copyOf(itemMappings);

        // 동일 점포·품목에 여러 대응 관계가 등록되는 것을 방지한다.
        long distinctCount = itemMappings.stream()
                .map(mapping -> new MappingKey(
                        mapping.storeId(),
                        mapping.itemId()))
                .distinct()
                .count();

        if (distinctCount != itemMappings.size()) {
            throw new IllegalArgumentException(
                    "동일 점포와 품목의 상권 대응 설정이 중복되었습니다.");
        }
    }

    /**
     * 현재 점포와 품목에 연결된 상권 비교 정보를 조회한다.
     * 다른 점포의 대응 정보는 사용하지 않는다.
     */
    public java.util.Optional<ItemMapping> findMapping(
            long storeId,
            long itemId) {

        return itemMappings.stream()
                .filter(mapping -> mapping.storeId() == storeId)
                .filter(mapping -> mapping.itemId() == itemId)
                .findFirst();
    }

    /** 점포와 품목을 함께 사용해 대응 관계의 중복을 검사한다. */
    private record MappingKey(
            long storeId,
            long itemId
    ) {}

    /**
     * 매장에 등록된 품목과 상권 비교 자료의 대응 관계다.
     * 품목명을 이용한 임의 추측이나 단위 변환은 수행하지 않는다.
     */
    public record ItemMapping(
            long storeId,
            long itemId,
            String itemKey,
            long referenceId
    ) {

        /** 잘못된 대응 설정은 애플리케이션 기동 시 거절한다. */
        public ItemMapping {

            // 점포, 품목 및 상권 자료의 식별자는 양수여야 한다.
            if (storeId < 1 || itemId < 1 || referenceId < 1) {
                throw new IllegalArgumentException(
                        "점포·품목·상권 자료 ID는 양수여야 합니다.");
            }

            // DB의 상권 비교 품목 키 길이 제한을 적용한다.
            if (itemKey == null
                    || itemKey.isBlank()
                    || itemKey.length() > 150) {

                throw new IllegalArgumentException(
                        "상권 비교 품목 키는 1~150자로 입력해야 합니다.");
            }
        }
    }
}