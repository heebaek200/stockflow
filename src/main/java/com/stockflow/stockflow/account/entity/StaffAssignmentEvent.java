package com.stockflow.stockflow.account.entity;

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
import tools.jackson.databind.JsonNode;

/** 배정 변경 이력 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "staff_assignment_event")
public class StaffAssignmentEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assignment_id", nullable = false)
    private StaffAssignment assignment;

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

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "previous_permissions")
    private JsonNode previousPermissions;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "current_permissions", nullable = false)
    private JsonNode currentPermissions;

    /** 점주의 최초 배정 또는 계정 삭제에 따른 변경 이력을 생성한다. */
    public static StaffAssignmentEvent record(StaffAssignment assignment, Owner actor, LocalDateTime now,
            JsonNode previous) {
        StaffAssignmentEvent event = new StaffAssignmentEvent();
        event.assignment = assignment;
        event.actorType = ActorType.OWNER;
        event.actorOwner = actor;
        event.occurredAt = now;
        event.previousPermissions = previous;
        event.currentPermissions = assignment.permissions();
        return event;
    }
}
