-- 시연·운영의 신규 DB에는 공통 제약 SQL보다 이 스크립트를 먼저 적용한다.

CREATE TABLE owner_identity (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE owner (
    id                 BIGINT       NOT NULL PRIMARY KEY
  , account_uuid       VARCHAR(36)  NOT NULL DEFAULT (UUID()) UNIQUE
  , email              VARCHAR(254) NOT NULL
  , signup_method      VARCHAR(32)  NOT NULL
  , password_hash      VARCHAR(255) NULL
  , auth_version       BIGINT       NOT NULL DEFAULT 0
  , display_name       VARCHAR(100) NOT NULL
  , pending_payment_id BIGINT       NULL
  , pending_refund_id  BIGINT       NULL
  , created_at         DATETIME(6)  NOT NULL
  , updated_at         DATETIME(6)  NOT NULL
  , CONSTRAINT fk_owner_identity FOREIGN KEY (id) REFERENCES owner_identity (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE owner_withdrawal (
    owner_id BIGINT NOT NULL PRIMARY KEY,
    email VARCHAR(254) NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    signup_method VARCHAR(32) NOT NULL,
    withdrawn_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_owner_withdrawal_owner FOREIGN KEY (owner_id) REFERENCES owner_identity (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE owner_social_identity (
    id               BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY
  , owner_id         BIGINT       NOT NULL
  , provider_code    VARCHAR(32)  NOT NULL
  , provider_subject VARCHAR(255) NOT NULL
  , created_at       DATETIME(6)  NOT NULL
  , CONSTRAINT uq_owner_social_identity_owner_id UNIQUE (owner_id)
  , CONSTRAINT uq_owner_social_identity_provider_code_provider_subject UNIQUE (provider_code, provider_subject)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE staff (
    id            BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY
  , account_uuid  VARCHAR(36)  NOT NULL DEFAULT (UUID()) UNIQUE
  , owner_id      BIGINT       NOT NULL
  , login_id      VARCHAR(64)  NOT NULL
  , password_hash VARCHAR(255) NOT NULL
  , auth_version  BIGINT       NOT NULL DEFAULT 0
  , display_name  VARCHAR(100) NOT NULL
  , deleted_at    DATETIME(6)  NULL
  , created_at    DATETIME(6)  NOT NULL
  , updated_at    DATETIME(6)  NOT NULL
  , CONSTRAINT uq_staff_login_id UNIQUE (login_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE store (
    id                   BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY
  , owner_id             BIGINT       NOT NULL
  , name                 VARCHAR(100) NOT NULL
  , area_code            VARCHAR(64)  NULL
  , sales_band           VARCHAR(32)  NULL
  , size_band            VARCHAR(32)  NULL
  , stock_alert_time     TIME         NOT NULL DEFAULT '09:00:00'
  , stock_header_enabled BOOLEAN      NOT NULL DEFAULT TRUE
  , stock_email_enabled  BOOLEAN      NOT NULL DEFAULT TRUE
  , created_at           DATETIME(6)  NOT NULL
  , updated_at           DATETIME(6)  NOT NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE staff_assignment (
    id                  BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY
  , staff_id            BIGINT      NOT NULL
  , store_id            BIGINT      NOT NULL
  , can_view_dashboard  BOOLEAN     NOT NULL DEFAULT FALSE
  , can_correct_receipt BOOLEAN     NOT NULL DEFAULT FALSE
  , deleted_at          DATETIME(6) NULL
  , created_at          DATETIME(6) NOT NULL
  , updated_at          DATETIME(6) NOT NULL
  , CONSTRAINT uq_staff_assignment_staff_id UNIQUE (staff_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE staff_assignment_event (
    id                   BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY
  , assignment_id        BIGINT      NOT NULL
  , occurred_at          DATETIME(6) NOT NULL
  , actor_type           VARCHAR(32) NOT NULL
  , actor_owner_id       BIGINT      NULL
  , actor_staff_id       BIGINT      NULL
  , previous_permissions JSON        NULL
  , current_permissions  JSON        NOT NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE store_onboarding_step (
    id           BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY
  , store_id     BIGINT      NOT NULL
  , step_code    VARCHAR(32) NOT NULL
  , completed_at DATETIME(6) NULL
  , created_at   DATETIME(6) NOT NULL
  , updated_at   DATETIME(6) NOT NULL
  , CONSTRAINT uq_store_onboarding_step_store_id_step_code UNIQUE (store_id, step_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE store_usage_day (
    id            BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY
  , store_id      BIGINT      NOT NULL
  , business_date DATE        NOT NULL
  , closed_at     DATETIME(6) NULL
  , created_at    DATETIME(6) NOT NULL
  , updated_at    DATETIME(6) NOT NULL
  , CONSTRAINT uq_store_usage_day_store_id_business_date UNIQUE (store_id, business_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE item (
    id                      BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY
  , store_id                BIGINT       NOT NULL
  , name                    VARCHAR(150) NOT NULL
  , base_unit               VARCHAR(32)  NOT NULL
  , item_kind               VARCHAR(32)  NOT NULL
  , default_sale_unit_price BIGINT       NULL
  , deleted_at              DATETIME(6)  NULL
  , shortage_threshold      BIGINT       NULL
  , overstock_threshold     BIGINT       NULL
  , created_at              DATETIME(6)  NOT NULL
  , updated_at              DATETIME(6)  NOT NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE supplier (
    id         BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY
  , owner_id   BIGINT       NOT NULL
  , name       VARCHAR(150) NOT NULL
  , contact    VARCHAR(255) NULL
  , deleted_at DATETIME(6)  NULL
  , created_at DATETIME(6)  NOT NULL
  , updated_at DATETIME(6)  NOT NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE purchase_order (
    id          BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY
  , store_id    BIGINT      NOT NULL
  , supplier_id BIGINT      NOT NULL
  , ordered_on  DATE        NOT NULL
  , deleted_at  DATETIME(6) NULL
  , created_at  DATETIME(6) NOT NULL
  , updated_at  DATETIME(6) NOT NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE purchase_order_line (
    id                BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY
  , purchase_order_id BIGINT NOT NULL
  , item_id           BIGINT NOT NULL
  , quantity          BIGINT NOT NULL
  , base_unit         VARCHAR(32) NULL
  , CONSTRAINT uq_purchase_order_line_purchase_order_id_item_id UNIQUE (purchase_order_id, item_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE stock_receipt (
    id             BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY
  , store_id       BIGINT      NOT NULL
  , received_at    DATETIME(6) NOT NULL
  , actor_type     VARCHAR(32) NOT NULL
  , actor_owner_id BIGINT      NULL
  , actor_staff_id BIGINT      NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE stock_receipt_request (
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

CREATE TABLE stock_receipt_line (
    id               BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY
  , stock_receipt_id BIGINT NOT NULL
  , item_id          BIGINT NOT NULL
  , quantity         BIGINT NOT NULL
  , CONSTRAINT uq_stock_receipt_line_stock_receipt_id_item_id UNIQUE (stock_receipt_id, item_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE stock_balance (
    id         BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY
  , store_id   BIGINT      NOT NULL
  , item_id    BIGINT      NOT NULL
  , quantity   BIGINT      NOT NULL DEFAULT 0
  , version    BIGINT      NOT NULL DEFAULT 0
  , created_at DATETIME(6) NOT NULL
  , updated_at DATETIME(6) NOT NULL
  , CONSTRAINT uq_stock_balance_store_id_item_id UNIQUE (store_id, item_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE stocktake (
    id               BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY
  , stock_balance_id BIGINT      NOT NULL
  , counted_quantity BIGINT      NOT NULL
  , expected_version BIGINT      NOT NULL
  , counted_at       DATETIME(6) NOT NULL
  , actor_type       VARCHAR(32) NOT NULL
  , actor_owner_id   BIGINT      NULL
  , actor_staff_id   BIGINT      NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE stock_movement (
    id                       BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY
  , stock_balance_id         BIGINT       NOT NULL
  , balance_version          BIGINT       NOT NULL
  , movement_type            VARCHAR(32)  NOT NULL
  , quantity_before          BIGINT       NOT NULL
  , quantity_delta           BIGINT       NOT NULL
  , quantity_after           BIGINT       NOT NULL
  , business_date            DATE         NOT NULL
  , occurred_at              DATETIME(6)  NOT NULL
  , actor_type               VARCHAR(32)  NOT NULL
  , actor_owner_id           BIGINT       NULL
  , actor_staff_id           BIGINT       NULL
  , receipt_line_id          BIGINT       NULL
  , stocktake_id             BIGINT       NULL
  , revises_movement_id      BIGINT       NULL
  , reason                   VARCHAR(255) NULL
  , sale_unit_price_snapshot BIGINT       NULL
  , sales_amount_delta       BIGINT       NULL
  , CONSTRAINT uq_stock_movement_stock_balance_id_balance_version UNIQUE (stock_balance_id, balance_version)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE stock_deduction_request (
    store_id         BIGINT      NOT NULL
  , actor_type       VARCHAR(32) NOT NULL
  , actor_account_id BIGINT      NOT NULL
  , api_type         VARCHAR(16) NOT NULL
  , request_key      VARCHAR(36) NOT NULL
  , request_hash     BINARY(32)  NOT NULL
  , movement_id      BIGINT      NULL
  , response_body    JSON        NULL
  , PRIMARY KEY (store_id, actor_type, actor_account_id, api_type, request_key)
  , CONSTRAINT uq_stock_deduction_request_movement UNIQUE (movement_id)
  , CONSTRAINT fk_stock_deduction_request_movement FOREIGN KEY (movement_id) REFERENCES stock_movement (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE item_reorder_setting (
    id                     BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY
  , item_id                BIGINT       NOT NULL
  , lookback_days          SMALLINT     NOT NULL
  , coverage_days          SMALLINT     NOT NULL
  , lead_time_days         SMALLINT     NULL
  , shelf_life_days        SMALLINT     NULL
  , forecast_basis         VARCHAR(32)  NOT NULL
  , safety_stock_basis     VARCHAR(32)  NOT NULL
  , safety_stock_rate      DECIMAL(7,4) NOT NULL
  , minimum_order_quantity BIGINT       NOT NULL
  , order_multiple         BIGINT       NOT NULL
  , created_at             DATETIME(6)  NOT NULL
  , updated_at             DATETIME(6)  NOT NULL
  , CONSTRAINT uq_item_reorder_setting_item_id UNIQUE (item_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE store_season (
    id          BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY
  , store_id    BIGINT      NOT NULL
  , name        VARCHAR(50) NOT NULL
  , start_month SMALLINT    NOT NULL
  , start_day   SMALLINT    NOT NULL
  , end_month   SMALLINT    NOT NULL
  , end_day     SMALLINT    NOT NULL
  , created_at  DATETIME(6) NOT NULL
  , updated_at  DATETIME(6) NOT NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE recommendation_snapshot (
    id                   BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY
  , item_id              BIGINT      NOT NULL
  , calculated_at        DATETIME(6) NOT NULL
  , expected_receipt_on  DATE        NOT NULL
  , target_month         DATE        NOT NULL
  , recommended_quantity BIGINT      NOT NULL
  , source_type          VARCHAR(32) NOT NULL
  , calculation_input    JSON        NOT NULL
  , result_details       JSON        NOT NULL
  , ai_explanation       TEXT        NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE turnover_setting (
    id             BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY
  , item_id        BIGINT       NOT NULL
  , template_code  VARCHAR(32)  NOT NULL
  , custom_formula VARCHAR(500) NULL
  , created_at     DATETIME(6)  NOT NULL
  , updated_at     DATETIME(6)  NOT NULL
  , CONSTRAINT uq_turnover_setting_item_id UNIQUE (item_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE area_usage_reference (
    id                  BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY
  , area_code           VARCHAR(64)   NOT NULL
  , sales_band          VARCHAR(32)   NOT NULL
  , size_band           VARCHAR(32)   NOT NULL
  , item_key            VARCHAR(150)  NOT NULL
  , base_unit           VARCHAR(32)   NOT NULL
  , period_start        DATE          NOT NULL
  , period_end          DATE          NOT NULL
  , average_daily_usage DECIMAL(19,4) NOT NULL
  , source_key          VARCHAR(150)  NOT NULL
  , is_synthetic        BOOLEAN       NOT NULL
  , CONSTRAINT uq_area_usage_reference_area_code_sales_band_size_band_item_key_ UNIQUE (area_code, sales_band, size_band, item_key, base_unit, period_start, period_end, source_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE payment (
    id                    BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY
  , owner_id              BIGINT       NOT NULL
  , provider_code         VARCHAR(32)  NOT NULL
  , request_key           VARCHAR(100) NOT NULL
  , merchant_order_id     VARCHAR(64)  NOT NULL
  , provider_payment_id   VARCHAR(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NULL
  , amount                BIGINT       NOT NULL
  , status                VARCHAR(32)  NOT NULL
  , failure_code          VARCHAR(32)  NULL
  , requested_at          DATETIME(6)  NOT NULL
  , approved_at           DATETIME(6)  NULL
  , CONSTRAINT uq_payment_merchant_order_id UNIQUE (merchant_order_id)
  , CONSTRAINT uq_payment_owner_id_request_key UNIQUE (owner_id, request_key)
  , CONSTRAINT uq_payment_provider_code_provider_payment_id UNIQUE (provider_code, provider_payment_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE entitlement (
    id          BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY
  , owner_id    BIGINT      NOT NULL
  , payment_id  BIGINT      NOT NULL
  , acquired_at DATETIME(6) NOT NULL
  , starts_at   DATETIME(6) NOT NULL
  , expires_at  DATETIME(6) NOT NULL
  , CONSTRAINT uq_entitlement_payment_id UNIQUE (payment_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE refund (
    id                          BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY
  , payment_id                  BIGINT       NOT NULL
  , request_key                 VARCHAR(100) NOT NULL
  , portone_idempotency_key     VARCHAR(100) NOT NULL
  , provider_refund_id          VARCHAR(128) NULL
  , amount                      BIGINT       NOT NULL
  , status                      VARCHAR(32)  NOT NULL
  , requested_at                DATETIME(6)  NOT NULL
  , resolved_at                 DATETIME(6)  NULL
  , CONSTRAINT uq_refund_payment_id_request_key UNIQUE (payment_id, request_key)
  , CONSTRAINT uq_refund_portone_idempotency_key UNIQUE (portone_idempotency_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE notification (
    id             BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY
  , owner_id       BIGINT       NOT NULL
  , store_id       BIGINT       NULL
  , item_id        BIGINT       NULL
  , type_code      VARCHAR(32)  NOT NULL
  , event_key      VARCHAR(191) NOT NULL
  , notified_at    DATETIME(6)  NOT NULL
  , header_visible BOOLEAN      NOT NULL
  , read_at        DATETIME(6)  NULL
  , CONSTRAINT uq_notification_owner_id_event_key UNIQUE (owner_id, event_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE email_delivery (
    id              BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY
  , notification_id BIGINT       NOT NULL
  , status          VARCHAR(32)  NOT NULL
  , attempt_count   INT          NOT NULL DEFAULT 0
  , last_attempt_at DATETIME(6)  NULL
  , sent_at         DATETIME(6)  NULL
  , stock_item_name VARCHAR(150) NULL
  , stock_quantity  BIGINT       NULL
  , stock_threshold BIGINT       NULL
  , stock_base_unit VARCHAR(32)  NULL
  , CONSTRAINT uq_email_delivery_notification_id UNIQUE (notification_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

ALTER TABLE owner
  ADD CONSTRAINT fk_owner_pending_payment_id FOREIGN KEY (pending_payment_id) REFERENCES payment (id);

ALTER TABLE owner
  ADD CONSTRAINT fk_owner_pending_refund_id FOREIGN KEY (pending_refund_id) REFERENCES refund (id);

ALTER TABLE owner_social_identity
  ADD CONSTRAINT fk_owner_social_identity_owner_id FOREIGN KEY (owner_id) REFERENCES owner (id);

ALTER TABLE staff
  ADD CONSTRAINT fk_staff_owner_id FOREIGN KEY (owner_id) REFERENCES owner_identity (id);

ALTER TABLE store
  ADD CONSTRAINT fk_store_owner_id FOREIGN KEY (owner_id) REFERENCES owner_identity (id);

ALTER TABLE staff_assignment
  ADD CONSTRAINT fk_staff_assignment_staff_id FOREIGN KEY (staff_id) REFERENCES staff (id);

ALTER TABLE staff_assignment
  ADD CONSTRAINT fk_staff_assignment_store_id FOREIGN KEY (store_id) REFERENCES store (id);

ALTER TABLE staff_assignment_event
  ADD CONSTRAINT fk_staff_assignment_event_assignment_id FOREIGN KEY (assignment_id) REFERENCES staff_assignment (id);

ALTER TABLE staff_assignment_event
  ADD CONSTRAINT fk_staff_assignment_event_actor_owner_id FOREIGN KEY (actor_owner_id) REFERENCES owner_identity (id);

ALTER TABLE staff_assignment_event
  ADD CONSTRAINT fk_staff_assignment_event_actor_staff_id FOREIGN KEY (actor_staff_id) REFERENCES staff (id);

ALTER TABLE store_onboarding_step
  ADD CONSTRAINT fk_store_onboarding_step_store_id FOREIGN KEY (store_id) REFERENCES store (id);

ALTER TABLE store_usage_day
  ADD CONSTRAINT fk_store_usage_day_store_id FOREIGN KEY (store_id) REFERENCES store (id);

ALTER TABLE item
  ADD CONSTRAINT fk_item_store_id FOREIGN KEY (store_id) REFERENCES store (id);

ALTER TABLE supplier
  ADD CONSTRAINT fk_supplier_owner_id FOREIGN KEY (owner_id) REFERENCES owner_identity (id);

ALTER TABLE purchase_order
  ADD CONSTRAINT fk_purchase_order_store_id FOREIGN KEY (store_id) REFERENCES store (id);

ALTER TABLE purchase_order
  ADD CONSTRAINT fk_purchase_order_supplier_id FOREIGN KEY (supplier_id) REFERENCES supplier (id);

ALTER TABLE purchase_order_line
  ADD CONSTRAINT fk_purchase_order_line_purchase_order_id FOREIGN KEY (purchase_order_id) REFERENCES purchase_order (id);

ALTER TABLE purchase_order_line
  ADD CONSTRAINT fk_purchase_order_line_item_id FOREIGN KEY (item_id) REFERENCES item (id);

ALTER TABLE stock_receipt
  ADD CONSTRAINT fk_stock_receipt_store_id FOREIGN KEY (store_id) REFERENCES store (id);

ALTER TABLE stock_receipt
  ADD CONSTRAINT fk_stock_receipt_actor_owner_id FOREIGN KEY (actor_owner_id) REFERENCES owner_identity (id);

ALTER TABLE stock_receipt
  ADD CONSTRAINT fk_stock_receipt_actor_staff_id FOREIGN KEY (actor_staff_id) REFERENCES staff (id);

ALTER TABLE stock_receipt_line
  ADD CONSTRAINT fk_stock_receipt_line_stock_receipt_id FOREIGN KEY (stock_receipt_id) REFERENCES stock_receipt (id);

ALTER TABLE stock_receipt_line
  ADD CONSTRAINT fk_stock_receipt_line_item_id FOREIGN KEY (item_id) REFERENCES item (id);

ALTER TABLE stock_balance
  ADD CONSTRAINT fk_stock_balance_store_id FOREIGN KEY (store_id) REFERENCES store (id);

ALTER TABLE stock_balance
  ADD CONSTRAINT fk_stock_balance_item_id FOREIGN KEY (item_id) REFERENCES item (id);

ALTER TABLE stocktake
  ADD CONSTRAINT fk_stocktake_stock_balance_id FOREIGN KEY (stock_balance_id) REFERENCES stock_balance (id);

ALTER TABLE stocktake
  ADD CONSTRAINT fk_stocktake_actor_owner_id FOREIGN KEY (actor_owner_id) REFERENCES owner_identity (id);

ALTER TABLE stocktake
  ADD CONSTRAINT fk_stocktake_actor_staff_id FOREIGN KEY (actor_staff_id) REFERENCES staff (id);

ALTER TABLE stock_movement
  ADD CONSTRAINT fk_stock_movement_stock_balance_id FOREIGN KEY (stock_balance_id) REFERENCES stock_balance (id);

ALTER TABLE stock_movement
  ADD CONSTRAINT fk_stock_movement_actor_owner_id FOREIGN KEY (actor_owner_id) REFERENCES owner_identity (id);

ALTER TABLE stock_movement
  ADD CONSTRAINT fk_stock_movement_actor_staff_id FOREIGN KEY (actor_staff_id) REFERENCES staff (id);

ALTER TABLE stock_movement
  ADD CONSTRAINT fk_stock_movement_receipt_line_id FOREIGN KEY (receipt_line_id) REFERENCES stock_receipt_line (id);

ALTER TABLE stock_movement
  ADD CONSTRAINT fk_stock_movement_stocktake_id FOREIGN KEY (stocktake_id) REFERENCES stocktake (id);

ALTER TABLE stock_movement
  ADD CONSTRAINT fk_stock_movement_revises_movement_id FOREIGN KEY (revises_movement_id) REFERENCES stock_movement (id);

ALTER TABLE item_reorder_setting
  ADD CONSTRAINT fk_item_reorder_setting_item_id FOREIGN KEY (item_id) REFERENCES item (id);

ALTER TABLE store_season
  ADD CONSTRAINT fk_store_season_store_id FOREIGN KEY (store_id) REFERENCES store (id);

ALTER TABLE recommendation_snapshot
  ADD CONSTRAINT fk_recommendation_snapshot_item_id FOREIGN KEY (item_id) REFERENCES item (id);

ALTER TABLE turnover_setting
  ADD CONSTRAINT fk_turnover_setting_item_id FOREIGN KEY (item_id) REFERENCES item (id);

ALTER TABLE payment
  ADD CONSTRAINT fk_payment_owner_id FOREIGN KEY (owner_id) REFERENCES owner_identity (id);

ALTER TABLE entitlement
  ADD CONSTRAINT fk_entitlement_owner_id FOREIGN KEY (owner_id) REFERENCES owner_identity (id);

ALTER TABLE entitlement
  ADD CONSTRAINT fk_entitlement_payment_id FOREIGN KEY (payment_id) REFERENCES payment (id);

ALTER TABLE refund
  ADD CONSTRAINT fk_refund_payment_id FOREIGN KEY (payment_id) REFERENCES payment (id);

ALTER TABLE notification
  ADD CONSTRAINT fk_notification_owner_id FOREIGN KEY (owner_id) REFERENCES owner_identity (id);

ALTER TABLE notification
  ADD CONSTRAINT fk_notification_store_id FOREIGN KEY (store_id) REFERENCES store (id);

ALTER TABLE notification
  ADD CONSTRAINT fk_notification_item_id FOREIGN KEY (item_id) REFERENCES item (id);

ALTER TABLE email_delivery
  ADD CONSTRAINT fk_email_delivery_notification_id FOREIGN KEY (notification_id) REFERENCES notification (id);

CREATE TABLE owner_post (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    category VARCHAR(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL,
    title VARCHAR(100) NOT NULL,
    content VARCHAR(5000) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted_at DATETIME(6) NULL,
    INDEX fk_owner_post_owner_id (owner_id),
    INDEX brd1 (deleted_at, created_at, id),
    INDEX brd2 (owner_id, deleted_at, created_at, id),
    INDEX brd3 (deleted_at, title),
    CONSTRAINT fk_owner_post_owner_id FOREIGN KEY (owner_id) REFERENCES owner_identity (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE owner_post_comment (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    owner_post_id BIGINT NOT NULL,
    owner_id BIGINT NOT NULL,
    content VARCHAR(500) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted_at DATETIME(6) NULL,
    CONSTRAINT fk_owner_post_comment_owner_post_id FOREIGN KEY (owner_post_id) REFERENCES owner_post (id),
    CONSTRAINT fk_owner_post_comment_owner_id FOREIGN KEY (owner_id) REFERENCES owner_identity (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 기존 데이터와 마이그레이션 이력을 유지하며 인수인계 테이블을 추가한다.
CREATE TABLE handover_post (
    id                  BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY
  , store_id            BIGINT        NOT NULL
  , author_owner_id     BIGINT        NULL
  , author_staff_id     BIGINT        NULL
  , category            VARCHAR(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL
  , title               VARCHAR(100)  NOT NULL
  , content             VARCHAR(5000) NOT NULL
  , created_at          DATETIME(6)   NOT NULL
  , updated_at          DATETIME(6)   NOT NULL
  , deleted_at          DATETIME(6)   NULL
  , deleted_by_owner_id BIGINT        NULL
  , CONSTRAINT fk_handover_post_store FOREIGN KEY (store_id) REFERENCES store(id)
  , CONSTRAINT fk_handover_post_owner FOREIGN KEY (author_owner_id) REFERENCES owner_identity(id)
  , CONSTRAINT fk_handover_post_staff FOREIGN KEY (author_staff_id) REFERENCES staff(id)
  , CONSTRAINT fk_handover_post_deleted_by_owner FOREIGN KEY (deleted_by_owner_id) REFERENCES owner_identity(id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE handover_post_comment (
    id                  BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY
  , handover_post_id    BIGINT        NOT NULL
  , author_owner_id     BIGINT        NULL
  , author_staff_id     BIGINT        NULL
  , content             VARCHAR(500)  NOT NULL
  , created_at          DATETIME(6)   NOT NULL
  , updated_at          DATETIME(6)   NOT NULL
  , deleted_at          DATETIME(6)   NULL
  , deleted_by_owner_id BIGINT        NULL
  , CONSTRAINT fk_handover_comment_post FOREIGN KEY (handover_post_id) REFERENCES handover_post(id)
  , CONSTRAINT fk_handover_comment_owner FOREIGN KEY (author_owner_id) REFERENCES owner_identity(id)
  , CONSTRAINT fk_handover_comment_staff FOREIGN KEY (author_staff_id) REFERENCES staff(id)
  , CONSTRAINT fk_handover_comment_deleted_by_owner FOREIGN KEY (deleted_by_owner_id) REFERENCES owner_identity(id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
