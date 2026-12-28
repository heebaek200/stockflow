package com.stockflow.stockflow.inventory.entity;

import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.inventory.enums.ItemKind;
import com.stockflow.stockflow.store.entity.Store;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SourceType;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/** 품목 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "item")
public class Item {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @Column(name = "name", nullable = false, length = 150)
    private String name;
    @org.hibernate.annotations.ColumnDefault("1")
    @Column(name = "translation_source_version", nullable = false)
    private long translationSourceVersion = 1;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "base_unit", nullable = false, length = 32)
    private InventoryUnit baseUnit;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "item_kind", nullable = false, length = 32)
    private ItemKind itemKind;

    @Column(name = "default_sale_unit_price")
    private Long defaultSaleUnitPrice;

    @Column(name = "deleted_at", columnDefinition = "DATETIME(6)")
    private LocalDateTime deletedAt;

    @Column(name = "shortage_threshold")
    private Long shortageThreshold;

    @Column(name = "overstock_threshold")
    private Long overstockThreshold;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime updatedAt;

    /** 점포에 속한 새 품목을 만든다. 현재고 행은 등록 서비스에서 함께 저장한다. */
    public static Item create(Store store, String name, InventoryUnit baseUnit,
                              ItemKind itemKind, Long price, Long shortage, Long overstock) {
        Item item = new Item();
        item.store = store;
        item.updateDetails(name, baseUnit, itemKind, price, shortage, overstock);
        return item;
    }

    /** 서비스에서 재고 이력을 확인한 뒤 품목 기본 정보와 경고 기준을 변경한다. */
    public void updateDetails(String name, InventoryUnit baseUnit, ItemKind itemKind,
                              Long price, Long shortage, Long overstock) {
        if (this.name != null && !java.util.Objects.equals(this.name,name)) {
            translationSourceVersion = Math.incrementExact(translationSourceVersion);
        }
        this.name = name;
        this.baseUnit = baseUnit;
        this.itemKind = itemKind;
        this.defaultSaleUnitPrice = price;
        this.shortageThreshold = shortage;
        this.overstockThreshold = overstock;
    }

    /** 목록과 신규 업무에서 제외하면서 기존 현재고와 변동 이력의 참조를 보존한다. */
    public void markDeleted(LocalDateTime deletedAt) {
        this.deletedAt = deletedAt;
    }

}
