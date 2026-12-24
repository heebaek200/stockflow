package com.stockflow.stockflow.inventory.entity;

import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.entity.OwnerIdentity;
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
    private OwnerIdentity actorOwner;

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

    /** 현재고 변경 결과와 작업자, 후속 업무의 원본 참조를 한 변동 행에 기록한다. */
    public static StockMovement record(StockBalance balance, MovementType type,
                                       long before, long delta, LocalDate businessDate, LocalDateTime occurredAt,
                                       ActorType actorType, Owner owner, Staff staff, Source source) {
        StockMovement movement = new StockMovement();
        movement.stockBalance = balance;
        movement.balanceVersion = balance.getVersion();
        movement.movementType = type;
        movement.quantityBefore = before;
        movement.quantityDelta = delta;
        movement.quantityAfter = balance.getQuantity();
        movement.businessDate = businessDate;
        movement.occurredAt = occurredAt;
        movement.actorType = actorType;
        movement.actorOwner = owner;
        movement.actorStaff = staff;
        movement.receiptLine = source.receiptLine();
        movement.stocktake = source.stocktake();
        movement.revisesMovement = source.revisesMovement();
        movement.reason = source.reason();
        movement.saleUnitPriceSnapshot = source.saleUnitPriceSnapshot();
        movement.salesAmountDelta = source.salesAmountDelta();
        return movement;
    }

    /** 입고·실사·정정·판매처럼 별도 근거가 필요한 변동의 참조를 담는다. */
    public record Source(StockReceiptLine receiptLine, Stocktake stocktake,
                         StockMovement revisesMovement, String reason,
                         Long saleUnitPriceSnapshot, Long salesAmountDelta) {

        /** 초기 재고처럼 연결할 원본 기록이 없는 변동에 사용한다. */
        public static Source none() {
            return new Source(null, null, null, null, null, null);
        }
    }

}
