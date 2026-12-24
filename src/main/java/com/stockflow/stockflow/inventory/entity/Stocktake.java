package com.stockflow.stockflow.inventory.entity;

import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.entity.OwnerIdentity;
import com.stockflow.stockflow.account.entity.Staff;
import com.stockflow.stockflow.account.enums.ActorType;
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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 실사 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "stocktake")
public class Stocktake {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_balance_id", nullable = false)
    private StockBalance stockBalance;

    @Column(name = "counted_quantity", nullable = false)
    private Long countedQuantity;

    @Column(name = "expected_version", nullable = false)
    private Long expectedVersion;

    @Column(name = "counted_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime countedAt;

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

    /** 잠근 현재고의 실사 시작 버전, 실물 수량, 작업자를 기록한다. */
    public static Stocktake record(StockBalance balance, long countedQuantity,
                                   long expectedVersion, LocalDateTime countedAt,
                                   ActorType actorType, Owner owner, Staff staff) {
        Stocktake stocktake = new Stocktake();
        stocktake.stockBalance = balance;
        stocktake.countedQuantity = countedQuantity;
        stocktake.expectedVersion = expectedVersion;
        stocktake.countedAt = countedAt;
        stocktake.actorType = actorType;
        stocktake.actorOwner = owner;
        stocktake.actorStaff = staff;
        return stocktake;
    }
}
