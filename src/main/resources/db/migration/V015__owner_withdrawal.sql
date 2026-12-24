-- 첫 적용과 재실행 모두 앱과 배치의 DB 쓰기를 중지한 상태에서 mysql 클라이언트로 실행한다.
SET @owner_auth_version_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'owner' AND COLUMN_NAME = 'auth_version'
), 'DO 0', 'ALTER TABLE owner ADD COLUMN auth_version BIGINT NOT NULL DEFAULT 0');
PREPARE owner_auth_version_ddl FROM @owner_auth_version_ddl;
EXECUTE owner_auth_version_ddl;
DEALLOCATE PREPARE owner_auth_version_ddl;

CREATE TABLE IF NOT EXISTS owner_identity (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

INSERT INTO owner_identity (id)
SELECT o.id FROM owner o LEFT JOIN owner_identity i ON i.id = o.id WHERE i.id IS NULL;

-- 기존 owner가 AUTO_INCREMENT를 가진 단계에서만 종전의 다음 발급 번호를 이전한다.
-- 재실행 때 owner_identity의 번호가 뒤로 가지 않도록 현재 값도 비교한다.
SET @v015_stats_expiry = @@SESSION.information_schema_stats_expiry;
SET SESSION information_schema_stats_expiry = 0;
SET @next_owner_id = (SELECT AUTO_INCREMENT FROM information_schema.TABLES
                     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'owner');
SET @next_identity_id = (SELECT AUTO_INCREMENT FROM information_schema.TABLES
                        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'owner_identity');
SET SESSION information_schema_stats_expiry = @v015_stats_expiry;
SET @owner_identity_sequence = IF(@next_owner_id > @next_identity_id,
    CONCAT('ALTER TABLE owner_identity AUTO_INCREMENT = ', @next_owner_id), 'DO 0');
PREPARE owner_identity_sequence FROM @owner_identity_sequence;
EXECUTE owner_identity_sequence;
DEALLOCATE PREPARE owner_identity_sequence;

DROP PROCEDURE IF EXISTS stockflow_v015_move_owner_fk;
DELIMITER $$
CREATE PROCEDURE stockflow_v015_move_owner_fk(
    IN child_table VARCHAR(64), IN fk_name VARCHAR(64), IN child_column VARCHAR(64)
)
BEGIN
    DECLARE current_parent VARCHAR(64);
    DECLARE unexpected_fk VARCHAR(128);

    SELECT MAX(REFERENCED_TABLE_NAME) INTO current_parent
      FROM information_schema.KEY_COLUMN_USAGE
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = child_table
        AND CONSTRAINT_NAME = fk_name AND COLUMN_NAME = child_column;

    IF EXISTS (
        SELECT 1 FROM information_schema.KEY_COLUMN_USAGE
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = child_table
          AND COLUMN_NAME = child_column AND REFERENCED_TABLE_NAME IS NOT NULL
          AND CONSTRAINT_NAME <> fk_name
    ) OR (current_parent IS NOT NULL AND current_parent NOT IN ('owner', 'owner_identity')) THEN
        SET unexpected_fk = CONCAT('V015: unexpected foreign key on ', child_table, '.', child_column);
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = unexpected_fk;
    END IF;

    IF current_parent = 'owner' THEN
        SET @v015_fk_ddl = CONCAT('ALTER TABLE `', child_table, '` DROP FOREIGN KEY `', fk_name, '`');
        PREPARE v015_fk_ddl FROM @v015_fk_ddl;
        EXECUTE v015_fk_ddl;
        DEALLOCATE PREPARE v015_fk_ddl;
        SET current_parent = NULL;
    END IF;
    IF current_parent IS NULL THEN
        SET @v015_fk_ddl = CONCAT('ALTER TABLE `', child_table, '` ADD CONSTRAINT `', fk_name,
            '` FOREIGN KEY (`', child_column, '`) REFERENCES owner_identity (id)');
        PREPARE v015_fk_ddl FROM @v015_fk_ddl;
        EXECUTE v015_fk_ddl;
        DEALLOCATE PREPARE v015_fk_ddl;
    END IF;
END$$
DELIMITER ;

CALL stockflow_v015_move_owner_fk('staff', 'fk_staff_owner_id', 'owner_id');
CALL stockflow_v015_move_owner_fk('store', 'fk_store_owner_id', 'owner_id');
CALL stockflow_v015_move_owner_fk('staff_assignment_event', 'fk_staff_assignment_event_actor_owner_id', 'actor_owner_id');
CALL stockflow_v015_move_owner_fk('supplier', 'fk_supplier_owner_id', 'owner_id');
CALL stockflow_v015_move_owner_fk('stock_receipt', 'fk_stock_receipt_actor_owner_id', 'actor_owner_id');
CALL stockflow_v015_move_owner_fk('stocktake', 'fk_stocktake_actor_owner_id', 'actor_owner_id');
CALL stockflow_v015_move_owner_fk('stock_movement', 'fk_stock_movement_actor_owner_id', 'actor_owner_id');
CALL stockflow_v015_move_owner_fk('payment', 'fk_payment_owner_id', 'owner_id');
CALL stockflow_v015_move_owner_fk('entitlement', 'fk_entitlement_owner_id', 'owner_id');
CALL stockflow_v015_move_owner_fk('notification', 'fk_notification_owner_id', 'owner_id');
CALL stockflow_v015_move_owner_fk('owner_post', 'fk_owner_post_owner_id', 'owner_id');
CALL stockflow_v015_move_owner_fk('owner_post_comment', 'fk_owner_post_comment_owner_id', 'owner_id');
CALL stockflow_v015_move_owner_fk('handover_post', 'fk_handover_post_owner', 'author_owner_id');
CALL stockflow_v015_move_owner_fk('handover_post', 'fk_handover_post_deleted_by_owner', 'deleted_by_owner_id');
CALL stockflow_v015_move_owner_fk('handover_post_comment', 'fk_handover_comment_owner', 'author_owner_id');
CALL stockflow_v015_move_owner_fk('handover_post_comment', 'fk_handover_comment_deleted_by_owner', 'deleted_by_owner_id');
DROP PROCEDURE stockflow_v015_move_owner_fk;

-- 제거와 복구 사이에 끊겨도 다음 실행에서 존재 여부를 각각 확인한다.
SET @social_fk_exists = EXISTS (
    SELECT 1 FROM information_schema.KEY_COLUMN_USAGE
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'owner_social_identity'
      AND CONSTRAINT_NAME = 'fk_owner_social_identity_owner_id' AND REFERENCED_TABLE_NAME = 'owner'
);
SET @v015_drop_social_fk = IF(@next_owner_id IS NOT NULL AND @social_fk_exists,
    'ALTER TABLE owner_social_identity DROP FOREIGN KEY fk_owner_social_identity_owner_id', 'DO 0');
PREPARE v015_drop_social_fk FROM @v015_drop_social_fk;
EXECUTE v015_drop_social_fk;
DEALLOCATE PREPARE v015_drop_social_fk;

SET @v015_owner_identity_fk = IF(EXISTS (
    SELECT 1 FROM information_schema.KEY_COLUMN_USAGE
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'owner'
      AND CONSTRAINT_NAME = 'fk_owner_identity' AND REFERENCED_TABLE_NAME = 'owner_identity'
), 'DO 0', 'ALTER TABLE owner MODIFY COLUMN id BIGINT NOT NULL,
              ADD CONSTRAINT fk_owner_identity FOREIGN KEY (id) REFERENCES owner_identity (id)');
PREPARE v015_owner_identity_fk FROM @v015_owner_identity_fk;
EXECUTE v015_owner_identity_fk;
DEALLOCATE PREPARE v015_owner_identity_fk;

SET @v015_restore_social_fk = IF(@social_fk_exists AND @next_owner_id IS NULL, 'DO 0',
    'ALTER TABLE owner_social_identity ADD CONSTRAINT fk_owner_social_identity_owner_id FOREIGN KEY (owner_id) REFERENCES owner (id)');
PREPARE v015_restore_social_fk FROM @v015_restore_social_fk;
EXECUTE v015_restore_social_fk;
DEALLOCATE PREPARE v015_restore_social_fk;

CREATE TABLE IF NOT EXISTS owner_withdrawal (
    owner_id BIGINT NOT NULL PRIMARY KEY,
    email VARCHAR(254) NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    signup_method VARCHAR(32) NOT NULL,
    withdrawn_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_owner_withdrawal_owner FOREIGN KEY (owner_id) REFERENCES owner_identity (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
