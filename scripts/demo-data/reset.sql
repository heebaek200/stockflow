-- #200. 시연 전용 새 연결에서 운영 매뉴얼의 확인값을 설정한 뒤 파일 전체를 한 번 실행한다.
-- 오류 시 재적재와 서비스 재개를 중단한다. 스키마·제약·AUTO_INCREMENT는 변경하지 않는다.
DELIMITER $$
SET @sf200_allowed = FALSE, @sf200_reset_complete = FALSE$$
SET @sf200_target_ok = COALESCE(
    ((CAST(@sf200_environment AS BINARY) = 'demo' AND CAST(DATABASE() AS BINARY) = 'stockflow')
     OR (CAST(@sf200_environment AS BINARY) = 'ci' AND CAST(DATABASE() AS BINARY) = 'stockflow_seed_88'))
    AND CAST(@sf200_server_uuid AS BINARY) = CAST(@@GLOBAL.server_uuid AS BINARY)
    AND VERSION() LIKE '8.4.%'
    AND NOT @@GLOBAL.read_only
    AND NOT @@SESSION.transaction_read_only
    AND @@SESSION.foreign_key_checks
  , FALSE
)$$
-- QA 계정은 유지하므로 접속 중단 안내와 잔여 연결 확인을 구분한다.
SET @sf200_stopped = CAST(@sf200_qa_notified AS BINARY) <=> '1'
                 AND CAST(@sf200_qa_connections AS BINARY) <=> '0'
                 AND CAST(@sf200_writes_stopped AS BINARY) <=> '1'$$
SET @sf200_backup = CAST(@sf200_backup_ready AS BINARY) <=> '1'
                AND CAST(@sf200_restore_ready AS BINARY) <=> '1'$$
SET @sf200_redis_ok = CAST(@sf200_redis_remaining AS BINARY) <=> '0'$$
-- 이전 시도의 확인값으로 두 번째 초기화를 승인하지 않는다.
SET @sf200_environment = NULL, @sf200_server_uuid = NULL
  , @sf200_qa_notified = NULL, @sf200_qa_connections = NULL
  , @sf200_writes_stopped = NULL, @sf200_backup_ready = NULL, @sf200_restore_ready = NULL
  , @sf200_redis_remaining = NULL$$
SET @sf200_routine_ok = NOT EXISTS (
    SELECT 1
      FROM information_schema.routines
     WHERE routine_schema = DATABASE()
       AND routine_type = 'PROCEDURE'
       AND routine_name = 'stockflow_reset_demo_200'
       AND NOT (CAST(routine_comment AS BINARY) <=> 'StockFlow demo reset #200 v1')
)$$
CREATE TEMPORARY TABLE sf200_preflight (
    CONSTRAINT chk_sf200_target  CHECK (target_ok = 1)
  , CONSTRAINT chk_sf200_stopped CHECK (stopped = 1)
  , CONSTRAINT chk_sf200_backup  CHECK (backup_ok = 1)
  , CONSTRAINT chk_sf200_redis   CHECK (redis_ok = 1)
  , CONSTRAINT chk_sf200_routine CHECK (routine_ok = 1)
)
AS SELECT @sf200_target_ok AS target_ok
        , @sf200_stopped AS stopped
        , @sf200_backup AS backup_ok
        , @sf200_redis_ok AS redis_ok
        , @sf200_routine_ok AS routine_ok$$
DROP TEMPORARY TABLE IF EXISTS sf200_preflight$$

-- #88과 같이 오류 후에도 실행을 계속하는 클라이언트의 DDL과 기존 루틴 호출을 차단한다.
SET @sf200_allowed = @sf200_target_ok AND @sf200_stopped AND @sf200_backup
                 AND @sf200_redis_ok AND @sf200_routine_ok$$
SET @sf200_read_only = @@SESSION.transaction_read_only$$
SET SESSION transaction_read_only = IF(@sf200_allowed, @sf200_read_only, TRUE)$$
DROP PROCEDURE IF EXISTS stockflow_reset_demo_200$$
CREATE PROCEDURE stockflow_reset_demo_200()
COMMENT 'StockFlow demo reset #200 v1'
SQL SECURITY INVOKER
BEGIN
    DECLARE v_safe_updates BOOLEAN DEFAULT @@SESSION.sql_safe_updates;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        SET SESSION sql_safe_updates = v_safe_updates;
        RESIGNAL;
    END;

    IF NOT (@sf200_allowed <=> 1) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Confirm demo maintenance prerequisites';
    END IF;
    SET @sf200_allowed = FALSE;
    SET TRANSACTION ISOLATION LEVEL SERIALIZABLE;
    START TRANSACTION;

    -- 새 업무 테이블이 생기면 삭제 순서를 검토하기 전까지 중단한다.
    IF (SELECT COUNT(*) <> 33 OR SUM(engine <> 'InnoDB') > 0
          FROM information_schema.tables
         WHERE table_schema = DATABASE()
           AND table_type = 'BASE TABLE'
           AND table_name NOT IN ('payment_provider_code', 'common_schema_history'))
       OR (SELECT COUNT(*) FROM payment_provider_code WHERE code IN ('KAKAOPAY', 'TOSS_PAY', 'TOSS_PAYMENTS')) <> 3 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unexpected demo schema or storage engine';
    END IF;
    -- #88 최초 적재 표식이 모두 있는 DB만 대상으로 한다.
    IF (SELECT COUNT(*)
          FROM payment p
          JOIN entitlement e ON e.payment_id = p.id AND e.owner_id = p.owner_id
         WHERE p.owner_id BETWEEN 880001 AND 880007
           AND p.merchant_order_id = CONCAT('sf88-v1-plan-', p.owner_id, '-0')
           AND p.request_key = CONCAT('sf88-v1-request-', p.owner_id, '-0')
           AND p.provider_payment_id = CONCAT('sf88-v1-approved-', p.owner_id, '-0')) <> 7 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Missing demo seed markers';
    END IF;
    IF EXISTS (SELECT 1 FROM payment WHERE status = 'PENDING')
       OR EXISTS (SELECT 1 FROM refund WHERE status = 'PENDING')
       OR EXISTS (SELECT 1 FROM owner WHERE pending_payment_id IS NOT NULL OR pending_refund_id IS NOT NULL) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Unresolved payment or refund';
    END IF;

    SET SESSION sql_safe_updates = FALSE;
    DELETE FROM email_delivery;
    DELETE FROM notification;
    DELETE FROM handover_post_comment;
    DELETE FROM handover_post;
    DELETE FROM owner_post_comment;
    DELETE FROM owner_post;
    DELETE FROM recommendation_snapshot;
    DELETE FROM turnover_setting;
    DELETE FROM item_reorder_setting;
    DELETE FROM store_season;
    DELETE FROM stock_deduction_request;
    -- 정정·취소는 앞서 생성한 원장 행을 참조하므로 최신 기록부터 제거한다.
    DELETE FROM stock_movement ORDER BY id DESC;
    DELETE FROM stocktake;
    DELETE FROM stock_balance;
    DELETE FROM stock_receipt_request;
    DELETE FROM stock_receipt_line;
    DELETE FROM stock_receipt;
    DELETE FROM purchase_order_line;
    DELETE FROM purchase_order;
    DELETE FROM supplier;
    DELETE FROM item;
    DELETE FROM area_usage_reference;
    DELETE FROM store_onboarding_step;
    DELETE FROM store_usage_day;
    DELETE FROM staff_assignment_event;
    DELETE FROM staff_assignment;
    DELETE FROM staff;
    DELETE FROM store;
    DELETE FROM refund;
    DELETE FROM entitlement;
    DELETE FROM payment;
    DELETE FROM owner_social_identity;
    DELETE FROM owner;
    SET SESSION sql_safe_updates = v_safe_updates;
    COMMIT;
    SET @sf200_reset_complete = TRUE;
END$$
DELIMITER ;

SET @sf200_call = IF(@sf200_allowed, 'CALL stockflow_reset_demo_200()', 'DO 0');
PREPARE sf200_call FROM @sf200_call;
EXECUTE sf200_call;
DEALLOCATE PREPARE sf200_call;
DROP PROCEDURE stockflow_reset_demo_200;
SET SESSION transaction_read_only = @sf200_read_only;
SELECT @sf200_reset_complete AS reset_complete;
