package com.stockflow.stockflow.recommendation.repository;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.recommendation.entity.AreaUsageReference;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 매장 자체 소비 이력이 부족할 때 사용할 상권 비교 데이터를 조회한다. */
public interface AreaUsageReferenceRepository
        extends JpaRepository<AreaUsageReference, Long> {

    /**
     * 지역·매출 수준·매장 규모·비교 품목 키·기준 단위가 일치하는 후보를 조회한다.
     * 다른 상권이나 다른 기준 단위의 소비량은 추천 근거에 포함하지 않는다.
     * 집계 기간과 출처가 다른 후보는 임의로 한 건만 선택하지 않는다.
     */
    @Query("""
            select reference
            from AreaUsageReference reference
            where reference.areaCode = :areaCode
              and reference.salesBand = :salesBand
              and reference.sizeBand = :sizeBand
              and reference.itemKey = :itemKey
              and reference.baseUnit = :baseUnit
            """)
    List<AreaUsageReference> findComparableReferences(
            @Param("areaCode") String areaCode,
            @Param("salesBand") String salesBand,
            @Param("sizeBand") String sizeBand,
            @Param("itemKey") String itemKey,
            @Param("baseUnit") InventoryUnit baseUnit);
}