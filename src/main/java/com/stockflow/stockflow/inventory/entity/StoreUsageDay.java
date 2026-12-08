package com.stockflow.stockflow.inventory.entity;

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
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.SourceType;

/** 일별 소비 입력 마감 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "store_usage_day", uniqueConstraints = {
        @UniqueConstraint(name = "uq_store_usage_day_store_id", columnNames = {"store_id", "business_date"})
})
public class StoreUsageDay {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @Column(name = "business_date", nullable = false)
    private LocalDate businessDate;

    @Column(name = "closed_at", columnDefinition = "DATETIME(6)")
    private LocalDateTime closedAt;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime updatedAt;

    /** 점포의 업무일에 첫 마감 상태를 기록한다. */
    public static StoreUsageDay close(Store store, LocalDate businessDate, LocalDateTime nowUtc) {
        StoreUsageDay day = new StoreUsageDay();
        day.store = store;
        day.businessDate = businessDate;
        day.closedAt = nowUtc;
        return day;
    }

    /** 같은 상태를 다시 저장하면 기존 마감 시각을 유지한다. */
    public void changeClosure(boolean closed, LocalDateTime nowUtc) {
        if (closed == (closedAt != null)) {
            return;
        }

        // 마감 해제는 상태만 바꾼다. 해당 업무일의 판매·소비 기록은 그대로 남는다.
        closedAt = closed ? nowUtc : null;
    }
}
