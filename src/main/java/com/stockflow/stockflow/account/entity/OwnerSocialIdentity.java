package com.stockflow.stockflow.account.entity;

import com.stockflow.stockflow.account.enums.SocialProvider;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SourceType;
import org.hibernate.type.SqlTypes;

/** 점주 소셜 식별자 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "owner_social_identity", uniqueConstraints = {
        @UniqueConstraint(name = "uq_owner_social_identity_provider_code", columnNames = {"provider_code", "provider_subject"})
})
public class OwnerSocialIdentity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private Owner owner;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "provider_code", nullable = false, length = 32)
    private SocialProvider providerCode;

    @Column(name = "provider_subject", nullable = false, length = 255)
    private String providerSubject;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime createdAt;

    /** 가입 방식과 같은 제공자의 검증된 외부 식별자를 점주에 연결한다. */
    public static OwnerSocialIdentity create(Owner owner, SocialProvider provider, String subject) {
        if (!owner.getSignupMethod().name().equals(provider.name())) throw new IllegalArgumentException("Provider mismatch");
        OwnerSocialIdentity identity = new OwnerSocialIdentity();
        identity.owner = owner;
        identity.providerCode = provider;
        identity.providerSubject = subject;
        return identity;
    }
}
