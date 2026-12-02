package com.stockflow.stockflow.recommendation.entity;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 상권 비교 데이터 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "area_usage_reference", uniqueConstraints = {
        @UniqueConstraint(name = "uq_area_usage_reference_area_code", columnNames = {"area_code", "sales_band", "size_band", "item_key", "base_unit", "period_start", "period_end", "source_key"})
})
public class AreaUsageReference {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @Column(name = "area_code", nullable = false, length = 64)
    private String areaCode;

    @Column(name = "sales_band", nullable = false, length = 32)
    private String salesBand;

    @Column(name = "size_band", nullable = false, length = 32)
    private String sizeBand;

    @Column(name = "item_key", nullable = false, length = 150)
    private String itemKey;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "base_unit", nullable = false, length = 32)
    private InventoryUnit baseUnit;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", nullable = false)
    private LocalDate periodEnd;

    @Column(name = "average_daily_usage", nullable = false, precision = 19, scale = 4)
    private BigDecimal averageDailyUsage;

    @Column(name = "source_key", nullable = false, length = 150)
    private String sourceKey;

    @Column(name = "is_synthetic", nullable = false)
    private Boolean isSynthetic;
}
