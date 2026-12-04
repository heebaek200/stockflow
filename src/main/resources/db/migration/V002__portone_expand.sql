ALTER TABLE refund
  ADD COLUMN portone_idempotency_key VARCHAR(100) NULL
  , ALGORITHM = INSTANT;

ALTER TABLE refund
  ADD CONSTRAINT uq_refund_portone_idempotency_key UNIQUE (portone_idempotency_key)
  , ALGORITHM = INPLACE
  , LOCK = NONE;
