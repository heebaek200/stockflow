package com.stockflow.stockflow.account.entity;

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
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.SourceType;
import org.hibernate.annotations.ColumnDefault;

/** 점원 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "staff", uniqueConstraints = @jakarta.persistence.UniqueConstraint(name = "uq_staff_login_id", columnNames = "login_id"))
public class Staff {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @Generated
    @ColumnDefault("(UUID())")
    @Column(name = "account_uuid", nullable = false, unique = true, updatable = false, length = 36)
    private String accountUuid;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private OwnerIdentity owner;

    @Column(name = "login_id", nullable = false, length = 64)
    private String loginId;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @ColumnDefault("0")
    @Column(name = "auth_version", nullable = false)
    private long authVersion;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "deleted_at", columnDefinition = "DATETIME(6)")
    private LocalDateTime deletedAt;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime updatedAt;

    /** 로그인 ID를 변형하지 않고 점주 소유의 점원 계정을 생성한다. */
    public static Staff create(Owner owner, String loginId, String displayName, String passwordHash) {
        Staff member = new Staff();
        member.owner = owner;
        member.loginId = loginId;
        member.displayName = displayName;
        member.passwordHash = passwordHash;
        return member;
    }

    /** 비밀번호 저장과 함께 이전 로그인 전체를 무효화한다. */
    public void changePassword(String hash) {
        passwordHash = hash;
        authVersion = Math.incrementExact(authVersion);
    }

    /** 작업자 참조를 보존하면서 계정을 삭제하고 이전 로그인을 무효화한다. */
    public void delete(LocalDateTime now) {
        deletedAt = now;
        authVersion = Math.incrementExact(authVersion);
    }
}
