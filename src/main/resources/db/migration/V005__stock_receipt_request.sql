-- 기존 입고는 보존하고, 신규 요청 키를 실입고 트랜잭션과 함께 기록할 테이블을 추가한다.
CREATE TABLE IF NOT EXISTS stock_receipt_request (
    store_id         BIGINT      NOT NULL
  , actor_type       VARCHAR(32) NOT NULL
  , actor_account_id BIGINT      NOT NULL
  , request_key      VARCHAR(36) NOT NULL
  , request_hash     BINARY(32)  NOT NULL
  , receipt_id       BIGINT      NULL
  , response_body    JSON        NULL
  , PRIMARY KEY (store_id, actor_type, actor_account_id, request_key)
  , CONSTRAINT uq_stock_receipt_request_receipt UNIQUE (receipt_id)
  , CONSTRAINT fk_stock_receipt_request_receipt FOREIGN KEY (receipt_id) REFERENCES stock_receipt (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
