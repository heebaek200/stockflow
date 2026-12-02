package com.stockflow.stockflow.inventory.entity;

import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.entity.Staff;
import com.stockflow.stockflow.account.enums.ActorType;
import com.stockflow.stockflow.inventory.enums.MovementType;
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
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 재고 변동 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "stock_movement", uniqueConstraints = {
        @UniqueConstraint(name = "uq_stock_movement_stock_balance_id", columnNames = {"stock_balance_id", "balance_version"})
})
public class StockMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_balance_id", nullable = false)
    private StockBalance stockBalance;

    @Column(name = "balance_version", nullable = false)
    private Long balanceVersion;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "movement_type", nullable = false, length = 32)
    private MovementType movementType;

    @Column(name = "quantity_before", nullable = false)
    private Long quantityBefore;

    @Column(name = "quantity_delta", nullable = false)
    private Long quantityDelta;

    @Column(name = "quantity_after", nullable = false)
    private Long quantityAfter;

    @Column(name = "business_date", nullable = false)
    private LocalDate businessDate;

    @Column(name = "occurred_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime occurredAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "actor_type", nullable = false, length = 32)
    private ActorType actorType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_owner_id")
    private Owner actorOwner;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_staff_id")
    private Staff actorStaff;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "receipt_line_id")
    private StockReceiptLine receiptLine;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stocktake_id")
    private Stocktake stocktake;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "revises_movement_id")
    private StockMovement revisesMovement;

    @Column(name = "reason", length = 255)
    private String reason;

    @Column(name = "sale_unit_price_snapshot")
    private Long saleUnitPriceSnapshot;

    @Column(name = "sales_amount_delta")
    private Long salesAmountDelta;
}
