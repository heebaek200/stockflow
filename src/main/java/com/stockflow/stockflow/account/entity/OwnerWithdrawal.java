package com.stockflow.stockflow.account.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import com.stockflow.stockflow.account.enums.SignupMethod;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 로그인 자격 정보를 제외한 점주 탈퇴 이력을 저장한다. */
@Entity
@Table(name = "owner_withdrawal")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OwnerWithdrawal {
    @Id
    @Column(name = "owner_id", nullable = false)
    private Long ownerId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id")
    private OwnerIdentity owner;

    @Column(name = "email", nullable = false, length = 254)
    private String email;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "signup_method", nullable = false, length = 32)
    private SignupMethod signupMethod;

    @Column(name = "withdrawn_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime withdrawnAt;

    public OwnerWithdrawal(Owner owner, LocalDateTime withdrawnAt) {
        this.owner = owner;
        this.email = owner.getEmail();
        this.displayName = owner.getDisplayName();
        this.signupMethod = owner.getSignupMethod();
        this.withdrawnAt = withdrawnAt;
    }
}
