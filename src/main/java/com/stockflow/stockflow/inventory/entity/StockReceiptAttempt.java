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

/** 실입고 요청을 식별하고 최초 커밋된 응답을 보관한다. */
@Entity
@Table(name = "stock_receipt_request")
public class StockReceiptAttempt {
    @EmbeddedId
    private Key key;

    @Column(name = "request_hash", nullable = false, columnDefinition = "BINARY(32)")
    private byte[] requestHash;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "receipt_id", unique = true)
    private StockReceipt receipt;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_body")
    private String responseBody;

    protected StockReceiptAttempt() {}

    /** 같은 점포와 인증된 작업자의 요청 키만 같은 저장 시도로 취급한다. */
    @Embeddable
    public record Key(
            @Column(name = "store_id") long storeId,
            @Column(name = "actor_type", length = 32) String actorType,
            @Column(name = "actor_account_id") long actorAccountId,
            @Column(name = "request_key", length = 36) String requestKey) {}
}
