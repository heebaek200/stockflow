package com.stockflow.stockflow.inventory.entity;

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

/** 실입고 상세 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "stock_receipt_line", uniqueConstraints = {
        @UniqueConstraint(name = "uq_stock_receipt_line_stock_receipt_id", columnNames = {"stock_receipt_id", "item_id"})
})
public class StockReceiptLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_receipt_id", nullable = false)
    private StockReceipt stockReceipt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false)
    private Item item;

    @Column(name = "quantity", nullable = false)
    private Long quantity;

    /** 입고 헤더에 품목과 최초 입고 수량을 연결한다. */
    public static StockReceiptLine record(StockReceipt receipt, Item item, long quantity) {
        StockReceiptLine line = new StockReceiptLine();
        line.stockReceipt = receipt;
        line.item = item;
        // 최초 수량은 이 행에 보존하고, 이후 변경은 재고 변동 이력에 기록한다.
        line.quantity = quantity;
        return line;
    }
}
