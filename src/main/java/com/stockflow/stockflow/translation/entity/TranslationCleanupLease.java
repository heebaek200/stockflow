package com.stockflow.stockflow.translation.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.*;
import org.hibernate.annotations.ColumnDefault;

/** 분산 정리 작업의 소유권·세대·완료 시각을 보존한다. */
@Entity @Getter @NoArgsConstructor(access=AccessLevel.PROTECTED)
@Table(name="translation_cleanup_lease")
public class TranslationCleanupLease {
    @Id @Column(name="job_key",length=64,columnDefinition="VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin")
    private String jobKey;
    @Column(name="lease_owner",columnDefinition="VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin")
    private String leaseOwner;
    @Column(nullable=false) @ColumnDefault("0")
    private long fence;
    @Column(name="lease_until",columnDefinition="DATETIME(6)")
    private LocalDateTime leaseUntil;
    @Column(name="last_completed_at",columnDefinition="DATETIME(6)")
    private LocalDateTime lastCompletedAt;
}
