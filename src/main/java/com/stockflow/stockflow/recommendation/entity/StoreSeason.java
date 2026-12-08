package com.stockflow.stockflow.recommendation.entity;

import com.stockflow.stockflow.store.entity.Store;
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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.SourceType;

/** 점포 시즌 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "store_season")
public class StoreSeason {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @Column(name = "name", nullable = false, length = 50)
    private String name;

    @Column(name = "start_month", nullable = false)
    private Short startMonth;

    @Column(name = "start_day", nullable = false)
    private Short startDay;

    @Column(name = "end_month", nullable = false)
    private Short endMonth;

    @Column(name = "end_day", nullable = false)
    private Short endDay;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime updatedAt;

    /** 검증을 마친 시즌 이름과 시작·종료 월일을 저장할 엔티티를 만든다. */
    public static StoreSeason create(Store store, String name, int startMonth, int startDay,
                                     int endMonth, int endDay) {
        StoreSeason season = new StoreSeason();
        season.store = store;
        season.name = name;
        season.startMonth = (short) startMonth;
        season.startDay = (short) startDay;
        season.endMonth = (short) endMonth;
        season.endDay = (short) endDay;
        return season;
    }
}
