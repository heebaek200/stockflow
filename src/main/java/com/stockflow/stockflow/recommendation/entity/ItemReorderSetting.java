package com.stockflow.stockflow.recommendation.entity;

import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.recommendation.enums.ForecastBasis;
import com.stockflow.stockflow.recommendation.enums.SafetyStockBasis;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SourceType;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/** 품목 추천 설정 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "item_reorder_setting")
public class ItemReorderSetting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false)
    private Item item;

    @Column(name = "lookback_days", nullable = false)
    private Short lookbackDays;

    @Column(name = "coverage_days", nullable = false)
    private Short coverageDays;

    @Column(name = "lead_time_days")
    private Short leadTimeDays;

    @Column(name = "shelf_life_days")
    private Short shelfLifeDays;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "forecast_basis", nullable = false, length = 32)
    private ForecastBasis forecastBasis;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "safety_stock_basis", nullable = false, length = 32)
    private SafetyStockBasis safetyStockBasis;

    @Column(name = "safety_stock_rate", nullable = false, precision = 7, scale = 4)
    private BigDecimal safetyStockRate;

    @Column(name = "minimum_order_quantity", nullable = false)
    private Long minimumOrderQuantity;

    @Column(name = "order_multiple", nullable = false)
    private Long orderMultiple;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime updatedAt;
}
