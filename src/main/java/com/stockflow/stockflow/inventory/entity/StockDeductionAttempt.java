package com.stockflow.stockflow.inventory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 판매·출고 요청을 식별하고 최초 성공 응답을 보관한다. */
@Entity
@Table(name = "stock_deduction_request")
public class StockDeductionAttempt {

    @EmbeddedId
    private Key key;

    // 같은 요청 키에 서로 다른 본문이 전달되는 것을 검사한다.
    @Column(name = "request_hash", nullable = false, columnDefinition = "BINARY(32)")
    private byte[] requestHash;

    // 최초 성공한 재고 변동과 요청 기록을 연결한다.
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "movement_id", unique = true)
    private StockMovement movement;

    // 재요청 시 최초 저장 당시의 재고 수량과 버전을 반환한다.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_body")
    private String responseBody;

    protected StockDeductionAttempt() {}

    /** 점포·작업자 역할·계정·API별로 요청 키를 구분한다. */
    @Embeddable
    public record Key(
            @Column(name = "store_id") long storeId,
            @Column(name = "actor_type", length = 32) String actorType,
            @Column(name = "actor_account_id") long actorAccountId,
            @Column(name = "api_type", length = 16) String apiType,
            @Column(name = "request_key", length = 36) String requestKey) {}
}