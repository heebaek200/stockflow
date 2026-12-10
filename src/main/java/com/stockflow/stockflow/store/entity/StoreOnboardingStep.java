package com.stockflow.stockflow.store.entity;

import com.stockflow.stockflow.store.enums.OnboardingStepCode;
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
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SourceType;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/** 첫 설정 단계 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "store_onboarding_step", uniqueConstraints = {
        @UniqueConstraint(name = "uq_store_onboarding_step_store_id", columnNames = {"store_id", "step_code"})
})
public class StoreOnboardingStep {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "step_code", nullable = false, length = 32)
    private OnboardingStepCode stepCode;

    @Column(name = "completed_at", columnDefinition = "DATETIME(6)")
    private LocalDateTime completedAt;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime updatedAt;

    /** 완료 시각을 아직 기록하지 않은 점포의 체크리스트 단계를 만든다. */
    public static StoreOnboardingStep start(Store store, OnboardingStepCode stepCode) {
        StoreOnboardingStep step = new StoreOnboardingStep();
        step.store = store;
        step.stepCode = stepCode;
        return step;
    }

    /** 같은 단계를 다시 완료해도 최초 완료 시각을 유지한다. */
    public void completeOnce(LocalDateTime completedAt) {
        if (this.completedAt == null) {
            this.completedAt = completedAt.truncatedTo(ChronoUnit.MICROS);
        }
    }

}
