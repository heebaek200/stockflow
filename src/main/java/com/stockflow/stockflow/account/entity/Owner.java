package com.stockflow.stockflow.account.entity;

import com.stockflow.stockflow.account.enums.SignupMethod;
import com.stockflow.stockflow.billing.entity.Payment;
import com.stockflow.stockflow.billing.entity.Refund;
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
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SourceType;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/** 점주 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "owner")
// 결제 등에서 읽은 과거 점주 정보로 인증 버전과 비밀번호를 덮어쓰지 않는다.
@DynamicUpdate
public class Owner {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @Generated
    @ColumnDefault("(UUID())")
    @Column(name = "account_uuid", nullable = false, unique = true, updatable = false, length = 36)
    private String accountUuid;

    @Column(name = "email", nullable = false, length = 254)
    private String email;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "signup_method", nullable = false, length = 32)
    private SignupMethod signupMethod;

    @Column(name = "password_hash", length = 255)
    private String passwordHash;

    @ColumnDefault("0")
    @Column(name = "auth_version", nullable = false)
    private long authVersion;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pending_payment_id")
    private Payment pendingPayment;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pending_refund_id")
    private Refund pendingRefund;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime updatedAt;

    /** 확인된 이메일과 비밀번호 해시로 직접 가입한 점주 계정을 생성한다. */
    public static Owner directSignup(String email, String displayName, String passwordHash) {
        Owner owner = new Owner();
        owner.email = email;
        owner.displayName = displayName;
        owner.passwordHash = passwordHash;
        owner.signupMethod = SignupMethod.EMAIL;
        return owner;
    }

    /** 소셜 제공자별 독립 점주를 만들며 직접 가입 비밀번호를 생성하지 않는다. */
    public static Owner socialSignup(String email, String displayName, SignupMethod method) {
        if (method == SignupMethod.EMAIL) throw new IllegalArgumentException("Use direct signup for EMAIL");
        Owner owner = new Owner();
        owner.email = email;
        owner.displayName = displayName;
        owner.signupMethod = method;
        return owner;
    }

    /** 검증된 표시 이름으로 변경한다. */
    public void changeDisplayName(String displayName) {
        this.displayName = displayName;
    }

    /** 검증된 비밀번호의 해시를 저장한다. */
    public void changePassword(String hash) {
        this.passwordHash = hash;
        this.authVersion = Math.incrementExact(authVersion);
    }
}
