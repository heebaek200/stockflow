package com.stockflow.stockflow.ordering.entity;

import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 발주 상세 테이블의 영속 상태를 관리한다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "purchase_order_line", uniqueConstraints = {
        @UniqueConstraint(name = "uq_purchase_order_line_purchase_order_id", columnNames = {"purchase_order_id", "item_id"})
})
public class PurchaseOrderLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false)
    private PurchaseOrder purchaseOrder;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false)
    private Item item;

    @Column(name = "quantity", nullable = false)
    private Long quantity;

    @Enumerated(EnumType.STRING)
    @Column(name = "base_unit", length = 32)
    private InventoryUnit baseUnit;

    /** 사용자 입력 순서에 따라 검증된 발주 품목과 수량을 연결한다. */
    public static PurchaseOrderLine create(PurchaseOrder order, Item item, long quantity) {
        return create(order, item, quantity, item.getBaseUnit());
    }

    /** 기존 상세 수정에서는 null을 포함한 저장 단위를 그대로 유지한다. */
    public static PurchaseOrderLine create(PurchaseOrder order, Item item, long quantity, InventoryUnit baseUnit) {
        PurchaseOrderLine line = new PurchaseOrderLine();
        line.purchaseOrder = order;
        line.item = item;
        line.quantity = quantity;
        line.baseUnit = baseUnit;
        return line;
    }
}
