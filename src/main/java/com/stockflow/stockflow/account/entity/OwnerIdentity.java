package com.stockflow.stockflow.account.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 점주 계정이 탈퇴한 뒤에도 업무 기록이 참조하는 점주 ID다. */
@Entity
@Table(name = "owner_identity")
@Inheritance(strategy = InheritanceType.JOINED)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OwnerIdentity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    /** 활성 계정이 제거된 뒤 기록에 표시할 기본 이름이다. */
    public String getDisplayName() {
        return "탈퇴한 점주";
    }
}
