package com.stockflow.stockflow.account.entity;

import com.stockflow.stockflow.store.entity.Store;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.SourceType;

/** 점원 배정 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "staff_assignment")
public class StaffAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "staff_id", nullable = false)
    private Staff staff;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "store_id", nullable = false)
    private Store store;

    @ColumnDefault("false")
    @Column(name = "can_view_dashboard", nullable = false)
    private Boolean canViewDashboard = false;

    @ColumnDefault("false")
    @Column(name = "can_correct_receipt", nullable = false)
    private Boolean canCorrectReceipt = false;

    @Column(name = "deleted_at", columnDefinition = "DATETIME(6)")
    private LocalDateTime deletedAt;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime updatedAt;

    /** 계정 생성과 같은 트랜잭션에서 고정 소속과 독립 권한을 설정한다. */
    public static StaffAssignment create(Staff staff, Store store, boolean dashboard, boolean receipt) {
        StaffAssignment assignment = new StaffAssignment();
        assignment.staff = staff;
        assignment.store = store;
        assignment.canViewDashboard = dashboard;
        assignment.canCorrectReceipt = receipt;
        return assignment;
    }

    /** 삭제 직전 또는 직후의 배정·권한 상태를 이력에 보존한다. */
    public tools.jackson.databind.JsonNode permissions() {
        return tools.jackson.databind.node.JsonNodeFactory.instance.objectNode()
                .put("assignmentActive", deletedAt == null)
                .put("canViewDashboard", canViewDashboard)
                .put("canCorrectReceipt", canCorrectReceipt);
    }

    /** 배정을 회수하며 재요청 또는 계정 삭제 시 기존 회수 시각은 보존한다. */
    public void delete(LocalDateTime now) {
        if (deletedAt == null) deletedAt = now;
        canViewDashboard = false;
        canCorrectReceipt = false;
    }

    /** 고정된 점포를 유지하고 복원 시 선택한 권한을 적용한다. */
    public void restore(boolean dashboard, boolean receipt) {
        deletedAt = null;
        changePermissions(dashboard, receipt);
    }

    /** 활성 배정의 독립 권한을 변경한다. 활성 여부와 이력은 서비스에서 검사한다. */
    public void changePermissions(boolean dashboard, boolean receipt) {
        canViewDashboard = dashboard;
        canCorrectReceipt = receipt;
    }
}
