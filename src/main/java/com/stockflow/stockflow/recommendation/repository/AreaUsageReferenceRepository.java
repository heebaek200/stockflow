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
     * 점포 조건과 품목 키, 기준 단위가 일치하는 상권 자료를 조회한다.
     * 지정된 참고 자료 ID가 있으면 DB에서 해당 자료만 조회한다.
     */
    @Query("""
            select reference
            from AreaUsageReference reference
            where reference.areaCode = :areaCode
              and reference.salesBand = :salesBand
              and reference.sizeBand = :sizeBand
              and reference.itemKey = :itemKey
              and reference.baseUnit = :baseUnit
              and (:referenceId is null or reference.id = :referenceId)
            """)
    List<AreaUsageReference> findComparableReferences(
            @Param("areaCode") String areaCode,
            @Param("salesBand") String salesBand,
            @Param("sizeBand") String sizeBand,
            @Param("itemKey") String itemKey,
            @Param("baseUnit") InventoryUnit baseUnit,
            @Param("referenceId") Long referenceId);
}