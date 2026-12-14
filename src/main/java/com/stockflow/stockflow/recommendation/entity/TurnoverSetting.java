package com.stockflow.stockflow.recommendation.entity;

import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.recommendation.enums.TurnoverTemplate;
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
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SourceType;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/** 회전율 설정 테이블의 영속 상태를 관리한다. */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "turnover_setting")
public class TurnoverSetting {
    /** 품목 잠금 아래에서 최초 설정을 만든다. */
    public static TurnoverSetting create(Item item, TurnoverTemplate template, String formula) {
        TurnoverSetting setting = new TurnoverSetting();
        setting.item = item;
        setting.update(template, formula);
        return setting;
    }

    /** 기본 템플릿에는 이전 사용자 수식을 남기지 않는다. */
    public void update(TurnoverTemplate template, String formula) {
        this.templateCode = template;
        this.customFormula = template == TurnoverTemplate.CUSTOM ? formula : null;
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false)
    private Item item;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "template_code", nullable = false, length = 32)
    private TurnoverTemplate templateCode;

    @Column(name = "custom_formula", length = 500)
    private String customFormula;

    @CreationTimestamp(source = SourceType.DB)
    @Column(name = "created_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime createdAt;

    @UpdateTimestamp(source = SourceType.DB)
    @Column(name = "updated_at", nullable = false, columnDefinition = "DATETIME(6)")
    private LocalDateTime updatedAt;
}
