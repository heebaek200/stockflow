UPDATE refund
   SET portone_idempotency_key = CONCAT('legacy-refund:', id)
 WHERE portone_idempotency_key IS NULL
   AND status IN ('FAILED', 'SUCCEEDED');

ALTER TABLE refund
  MODIFY COLUMN portone_idempotency_key VARCHAR(100) NOT NULL
  , ALGORITHM = INPLACE
  , LOCK = NONE;

ALTER TABLE payment
  DROP COLUMN checkout_redirect_url
  , ALGORITHM = INSTANT;

CREATE TABLE IF NOT EXISTS payment_provider_code (
    code VARCHAR(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL PRIMARY KEY
  , CONSTRAINT chk_payment_provider_code_allowed CHECK (code IN ('KAKAOPAY', 'TOSS_PAYMENTS', 'TOSS_PAY'))
) ENGINE = InnoDB;

INSERT INTO payment_provider_code (code)
VALUES ('KAKAOPAY'), ('TOSS_PAYMENTS'), ('TOSS_PAY')
ON DUPLICATE KEY UPDATE code = payment_provider_code.code;

ALTER TABLE payment
  ADD CONSTRAINT fk_payment_provider_code FOREIGN KEY (provider_code) REFERENCES payment_provider_code (code)
  , ALGORITHM = INPLACE
  , LOCK = NONE;

ALTER TABLE payment
  DROP CHECK chk_payment_provider_code_code
  , ALGORITHM = INPLACE
  , LOCK = NONE;
