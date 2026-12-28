package com.stockflow.stockflow.translation.entity;

import com.stockflow.stockflow.account.security.AccountRole;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import lombok.*;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 원문은 복제하지 않고 작업의 고유 범위·소유권과 검증된 결과만 보관한다. */
@Entity
@Getter
@NoArgsConstructor(access=AccessLevel.PROTECTED)
@Table(name="translation_entry", uniqueConstraints=@UniqueConstraint(name="uq_translation_source",
        columnNames={"resource_type","resource_id","field_name","source_version","target_language","policy_version"}),
        indexes={@Index(name="idx_translation_retry",columnList="status,next_attempt_at,lease_until"),
                @Index(name="idx_translation_invalidated",columnList="invalidated_at,id")})
public class TranslationEntry {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name="resource_type",nullable=false,columnDefinition="VARCHAR(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin")
    private TranslationResourceType resourceType;
    @Column(name="resource_id",nullable=false)
    private long resourceId;
    @Column(name="field_name",nullable=false,columnDefinition="VARCHAR(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin")
    private String fieldName;
    @Column(name="source_version",nullable=false)
    private long sourceVersion;
    @Column(name="target_language",nullable=false,columnDefinition="VARCHAR(5) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin")
    private String targetLanguage;
    @Column(name="policy_version",nullable=false,columnDefinition="VARCHAR(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin")
    private String policyVersion;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name="requested_by_type",nullable=false,columnDefinition="VARCHAR(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin")
    private AccountRole requestedByType;
    @Column(name="requested_by_id",nullable=false)
    private long requestedById;
    @Enumerated(EnumType.STRING) @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable=false,columnDefinition="VARCHAR(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin")
    private TranslationStatus status;
    @Column(name="translated_text",columnDefinition="TEXT")
    private String translatedText;
    @Column(name="lease_owner",columnDefinition="VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin")
    private String leaseOwner;
    @Column(nullable=false) @ColumnDefault("0")
    private long fence;
    @Column(name="lease_until",columnDefinition="DATETIME(6)")
    private LocalDateTime leaseUntil;
    @Column(name="attempt_count",nullable=false) @ColumnDefault("0")
    private int attemptCount;
    @Column(name="next_attempt_at",columnDefinition="DATETIME(6)")
    private LocalDateTime nextAttemptAt;
    @Column(name="failure_code",length=64)
    private String failureCode;
    @Column(name="invalidated_at",columnDefinition="DATETIME(6)")
    private LocalDateTime invalidatedAt;
    @Column(name="created_at",nullable=false,columnDefinition="DATETIME(6)")
    private LocalDateTime createdAt;
    @Column(name="updated_at",nullable=false,columnDefinition="DATETIME(6)")
    private LocalDateTime updatedAt;
}
