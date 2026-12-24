-- 판매·출고 요청의 중복 차감과 매출 중복 반영을 방지한다.
CREATE TABLE IF NOT EXISTS stock_deduction_request
(
    store_id         BIGINT      NOT NULL,
    actor_type       VARCHAR(32) NOT NULL,
    actor_account_id BIGINT      NOT NULL,
    api_type         VARCHAR(16) NOT NULL,
    request_key      VARCHAR(36) NOT NULL,
    request_hash     BINARY(32)  NOT NULL,
    movement_id      BIGINT      NULL,
    response_body    JSON        NULL,
    PRIMARY KEY (store_id, actor_type, actor_account_id, api_type, request_key),
    CONSTRAINT uq_stock_deduction_request_movement UNIQUE (movement_id),
    CONSTRAINT fk_stock_deduction_request_movement
        FOREIGN KEY (movement_id) REFERENCES stock_movement (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;