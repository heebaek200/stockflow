package com.stockflow.stockflow.ordering.entity;

import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.entity.OwnerIdentity;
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
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.SourceType;

/**
 * 거래처 테이블의 영속 상태를 관리한다.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "supplier")
public class Supplier {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private OwnerIdentity owner;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "contact", length = 255)
    private String contact;

    @Column(name = "deleted_at", columnDefinition = "DATETIME(6)")
    private LocalDateTime deletedAt;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime updatedAt;

    /** 점주 소유 거래처를 생성한다. */
    public static Supplier create(Owner owner, String name, String contact) {
        Supplier supplier = new Supplier();
        supplier.owner = owner;
        supplier.update(name, contact);
        return supplier;
    }

    /** 검증된 이름과 연락처를 반영한다. */
    public void update(String name, String contact) {
        this.name = name;
        this.contact = contact;
    }

    /** 기존 발주가 참조할 거래처는 남기고 신규 선택에서 제외한다. */
    public void markDeleted(LocalDateTime now) {
        this.deletedAt = now;
    }
}
