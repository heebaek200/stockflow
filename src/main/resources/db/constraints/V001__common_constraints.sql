ALTER TABLE owner
  ADD COLUMN local_email VARCHAR(254) GENERATED ALWAYS AS (CASE WHEN signup_method = 'EMAIL' THEN LOWER(TRIM(email)) END) VIRTUAL;

ALTER TABLE owner
  ADD CONSTRAINT uq_owner_local_email UNIQUE (local_email);

ALTER TABLE item
  ADD COLUMN active_name VARCHAR(150) GENERATED ALWAYS AS (CASE WHEN deleted_at IS NULL THEN TRIM(name) END) VIRTUAL;

ALTER TABLE item
  ADD CONSTRAINT uq_item_store_active_name UNIQUE (store_id, active_name);

ALTER TABLE owner_social_identity
  MODIFY COLUMN provider_subject VARCHAR(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL;

ALTER TABLE payment
  MODIFY COLUMN provider_payment_id VARCHAR(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NULL;

ALTER TABLE owner
  ADD CONSTRAINT chk_owner_1 CHECK ((signup_method = 'EMAIL' AND password_hash IS NOT NULL) OR (signup_method <> 'EMAIL' AND password_hash IS NULL));

ALTER TABLE owner
  ADD CONSTRAINT chk_owner_2 CHECK (pending_payment_id IS NULL OR pending_refund_id IS NULL);

ALTER TABLE item
  ADD CONSTRAINT chk_item_1 CHECK (shortage_threshold <= overstock_threshold);

ALTER TABLE item
  ADD CONSTRAINT chk_item_2 CHECK (default_sale_unit_price >= 0);

ALTER TABLE item
  ADD CONSTRAINT chk_item_3 CHECK (shortage_threshold >= 0);

ALTER TABLE item
  ADD CONSTRAINT chk_item_4 CHECK (overstock_threshold >= 0);

ALTER TABLE stock_movement
  ADD CONSTRAINT chk_stock_movement_1 CHECK (quantity_after = quantity_before + quantity_delta);

ALTER TABLE stock_movement
  ADD CONSTRAINT chk_stock_movement_2 CHECK (movement_type NOT IN ('CORRECTION', 'CANCELLATION') OR (revises_movement_id IS NOT NULL AND CHAR_LENGTH(TRIM(reason)) > 0 AND reason IS NOT NULL));

ALTER TABLE stock_movement
  ADD CONSTRAINT chk_stock_movement_3 CHECK (balance_version > 0);

ALTER TABLE stock_movement
  ADD CONSTRAINT chk_stock_movement_4 CHECK (quantity_before >= 0);

ALTER TABLE stock_movement
  ADD CONSTRAINT chk_stock_movement_5 CHECK (quantity_after >= 0);

ALTER TABLE stock_movement
  ADD CONSTRAINT chk_stock_movement_6 CHECK (sale_unit_price_snapshot >= 0);

ALTER TABLE area_usage_reference
  ADD CONSTRAINT chk_area_usage_reference_1 CHECK (period_start <= period_end);

ALTER TABLE area_usage_reference
  ADD CONSTRAINT chk_area_usage_reference_2 CHECK (average_daily_usage >= 0);

ALTER TABLE payment
  ADD CONSTRAINT chk_payment_1 CHECK (status <> 'FAILED' OR failure_code IS NOT NULL);

ALTER TABLE payment
  ADD CONSTRAINT chk_payment_2 CHECK (amount > 0);

ALTER TABLE entitlement
  ADD CONSTRAINT chk_entitlement_1 CHECK (starts_at < expires_at);

ALTER TABLE recommendation_snapshot
  ADD CONSTRAINT chk_recommendation_snapshot_1 CHECK (DAYOFMONTH(target_month) = 1);

ALTER TABLE recommendation_snapshot
  ADD CONSTRAINT chk_recommendation_snapshot_2 CHECK (recommended_quantity >= 0);

ALTER TABLE turnover_setting
  ADD CONSTRAINT chk_turnover_setting_1 CHECK (template_code <> 'CUSTOM' OR custom_formula IS NOT NULL);

ALTER TABLE purchase_order_line
  ADD CONSTRAINT chk_purchase_order_line_1 CHECK (quantity > 0);

ALTER TABLE stock_receipt_line
  ADD CONSTRAINT chk_stock_receipt_line_1 CHECK (quantity > 0);

ALTER TABLE stock_balance
  ADD CONSTRAINT chk_stock_balance_1 CHECK (quantity >= 0);

ALTER TABLE stock_balance
  ADD CONSTRAINT chk_stock_balance_2 CHECK (version >= 0);

ALTER TABLE stocktake
  ADD CONSTRAINT chk_stocktake_1 CHECK (counted_quantity >= 0);

ALTER TABLE stocktake
  ADD CONSTRAINT chk_stocktake_2 CHECK (expected_version >= 0);

ALTER TABLE item_reorder_setting
  ADD CONSTRAINT chk_item_reorder_setting_1 CHECK (lookback_days > 0);

ALTER TABLE item_reorder_setting
  ADD CONSTRAINT chk_item_reorder_setting_2 CHECK (coverage_days > 0);

ALTER TABLE item_reorder_setting
  ADD CONSTRAINT chk_item_reorder_setting_3 CHECK (lead_time_days >= 0);

ALTER TABLE item_reorder_setting
  ADD CONSTRAINT chk_item_reorder_setting_4 CHECK (shelf_life_days > 0);

ALTER TABLE item_reorder_setting
  ADD CONSTRAINT chk_item_reorder_setting_5 CHECK (safety_stock_rate BETWEEN 0 AND 1);

ALTER TABLE item_reorder_setting
  ADD CONSTRAINT chk_item_reorder_setting_6 CHECK (minimum_order_quantity > 0);

ALTER TABLE item_reorder_setting
  ADD CONSTRAINT chk_item_reorder_setting_7 CHECK (order_multiple > 0);

ALTER TABLE store_season
  ADD CONSTRAINT chk_store_season_1 CHECK (start_month BETWEEN 1 AND 12);

ALTER TABLE store_season
  ADD CONSTRAINT chk_store_season_2 CHECK (start_day BETWEEN 1 AND 31);

ALTER TABLE store_season
  ADD CONSTRAINT chk_store_season_3 CHECK (end_month BETWEEN 1 AND 12);

ALTER TABLE store_season
  ADD CONSTRAINT chk_store_season_4 CHECK (end_day BETWEEN 1 AND 31);

ALTER TABLE refund
  ADD CONSTRAINT chk_refund_1 CHECK (amount > 0);

ALTER TABLE email_delivery
  ADD CONSTRAINT chk_email_delivery_1 CHECK (attempt_count >= 0);

ALTER TABLE owner
  ADD CONSTRAINT chk_owner_signup_method_code CHECK (signup_method IN ('EMAIL', 'NAVER', 'GOOGLE'));

ALTER TABLE owner_social_identity
  ADD CONSTRAINT chk_owner_social_identity_provider_code_code CHECK (provider_code IN ('NAVER', 'GOOGLE'));

ALTER TABLE staff_assignment_event
  ADD CONSTRAINT chk_staff_assignment_event_actor_type_code CHECK (actor_type IN ('OWNER', 'STAFF', 'SYSTEM'));

ALTER TABLE store_onboarding_step
  ADD CONSTRAINT chk_store_onboarding_step_step_code_code CHECK (step_code IN ('STORE_REGISTRATION', 'ITEM_SETUP', 'INITIAL_STOCK', 'REORDER_SETTINGS', 'ALERT_SETTINGS'));

ALTER TABLE item
  ADD CONSTRAINT chk_item_base_unit_code CHECK (base_unit IN ('EA', 'G', 'ML'));

ALTER TABLE item
  ADD CONSTRAINT chk_item_item_kind_code CHECK (item_kind IN ('RETAIL', 'INGREDIENT'));

ALTER TABLE stock_receipt
  ADD CONSTRAINT chk_stock_receipt_actor_type_code CHECK (actor_type IN ('OWNER', 'STAFF', 'SYSTEM'));

ALTER TABLE stocktake
  ADD CONSTRAINT chk_stocktake_actor_type_code CHECK (actor_type IN ('OWNER', 'STAFF', 'SYSTEM'));

ALTER TABLE stock_movement
  ADD CONSTRAINT chk_stock_movement_movement_type_code CHECK (movement_type IN ('INITIAL_STOCK', 'RECEIPT', 'SALE', 'CONSUMPTION_ISSUE', 'OTHER_ISSUE', 'STOCKTAKE_ADJUSTMENT', 'CORRECTION', 'CANCELLATION'));

ALTER TABLE stock_movement
  ADD CONSTRAINT chk_stock_movement_actor_type_code CHECK (actor_type IN ('OWNER', 'STAFF', 'SYSTEM'));

ALTER TABLE item_reorder_setting
  ADD CONSTRAINT chk_item_reorder_setting_forecast_basis_code CHECK (forecast_basis IN ('DAILY_AVERAGE', 'MONTHLY_AVERAGE'));

ALTER TABLE item_reorder_setting
  ADD CONSTRAINT chk_item_reorder_setting_safety_stock_basis_code CHECK (safety_stock_basis IN ('DAILY_CONSUMPTION_PERCENT', 'LEAD_TIME_CONSUMPTION_PERCENT'));

ALTER TABLE recommendation_snapshot
  ADD CONSTRAINT chk_recommendation_snapshot_source_type_code CHECK (source_type IN ('STORE_HISTORY', 'AREA_REFERENCE'));

ALTER TABLE turnover_setting
  ADD CONSTRAINT chk_turnover_setting_template_code_code CHECK (template_code IN ('NET_SALES', 'CONSUMPTION_ISSUES', 'CUSTOM'));

ALTER TABLE area_usage_reference
  ADD CONSTRAINT chk_area_usage_reference_base_unit_code CHECK (base_unit IN ('EA', 'G', 'ML'));

ALTER TABLE payment
  ADD CONSTRAINT chk_payment_provider_code_code CHECK (provider_code IN ('KAKAOPAY', 'TOSS_PAYMENTS'));

ALTER TABLE payment
  ADD CONSTRAINT chk_payment_status_code CHECK (status IN ('PENDING', 'APPROVED', 'FAILED'));

ALTER TABLE payment
  ADD CONSTRAINT chk_payment_failure_code_code CHECK (failure_code IN ('PAYMENT_DECLINED', 'PAYMENT_CANCELLED'));

ALTER TABLE refund
  ADD CONSTRAINT chk_refund_status_code CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED'));

ALTER TABLE notification
  ADD CONSTRAINT chk_notification_type_code_code CHECK (type_code IN ('STOCK_SHORTAGE', 'STOCK_EXCESS', 'ENTITLEMENT_EXPIRY'));

ALTER TABLE email_delivery
  ADD CONSTRAINT chk_email_delivery_status_code CHECK (status IN ('PENDING', 'SENT', 'FAILED'));
