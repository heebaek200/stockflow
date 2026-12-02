package com.stockflow.stockflow.store.entity;

import com.stockflow.stockflow.account.entity.Owner;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.time.LocalTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.SourceType;

/** 점포 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "store")
public class Store {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private Owner owner;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "area_code", length = 64)
    private String areaCode;

    @Column(name = "sales_band", length = 32)
    private String salesBand;

    @Column(name = "size_band", length = 32)
    private String sizeBand;

    @ColumnDefault("'09:00:00'")
    @Column(name = "stock_alert_time", nullable = false, columnDefinition = "TIME")
    private LocalTime stockAlertTime = LocalTime.of(9, 0);

    @ColumnDefault("true")
    @Column(name = "stock_header_enabled", nullable = false)
    private Boolean stockHeaderEnabled = true;

    @ColumnDefault("true")
    @Column(name = "stock_email_enabled", nullable = false)
    private Boolean stockEmailEnabled = true;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime updatedAt;
}
