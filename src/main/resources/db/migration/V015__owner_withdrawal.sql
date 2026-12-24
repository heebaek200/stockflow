-- 적용 중에는 계정·업무 쓰기를 중지한다. 기존 점주 ID와 다음 발급 번호를 유지한다.
SET @owner_auth_version_ddl = IF(EXISTS (
    SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'owner' AND COLUMN_NAME = 'auth_version'
), 'DO 0', 'ALTER TABLE owner ADD COLUMN auth_version BIGINT NOT NULL DEFAULT 0');
PREPARE owner_auth_version_ddl FROM @owner_auth_version_ddl;
EXECUTE owner_auth_version_ddl;
DEALLOCATE PREPARE owner_auth_version_ddl;

SET @next_owner_id = (SELECT AUTO_INCREMENT FROM information_schema.TABLES
                     WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'owner');

CREATE TABLE owner_identity (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

INSERT INTO owner_identity (id) SELECT id FROM owner;
SET @owner_identity_sequence = CONCAT('ALTER TABLE owner_identity AUTO_INCREMENT = ', @next_owner_id);
PREPARE owner_identity_sequence FROM @owner_identity_sequence;
EXECUTE owner_identity_sequence;
DEALLOCATE PREPARE owner_identity_sequence;

ALTER TABLE staff DROP FOREIGN KEY fk_staff_owner_id;
ALTER TABLE staff
  ADD CONSTRAINT fk_staff_owner_id FOREIGN KEY (owner_id) REFERENCES owner_identity (id);

ALTER TABLE store DROP FOREIGN KEY fk_store_owner_id;
ALTER TABLE store
  ADD CONSTRAINT fk_store_owner_id FOREIGN KEY (owner_id) REFERENCES owner_identity (id);

ALTER TABLE staff_assignment_event DROP FOREIGN KEY fk_staff_assignment_event_actor_owner_id;
ALTER TABLE staff_assignment_event
  ADD CONSTRAINT fk_staff_assignment_event_actor_owner_id FOREIGN KEY (actor_owner_id) REFERENCES owner_identity (id);

ALTER TABLE supplier DROP FOREIGN KEY fk_supplier_owner_id;
ALTER TABLE supplier
  ADD CONSTRAINT fk_supplier_owner_id FOREIGN KEY (owner_id) REFERENCES owner_identity (id);

ALTER TABLE stock_receipt DROP FOREIGN KEY fk_stock_receipt_actor_owner_id;
ALTER TABLE stock_receipt
  ADD CONSTRAINT fk_stock_receipt_actor_owner_id FOREIGN KEY (actor_owner_id) REFERENCES owner_identity (id);

ALTER TABLE stocktake DROP FOREIGN KEY fk_stocktake_actor_owner_id;
ALTER TABLE stocktake
  ADD CONSTRAINT fk_stocktake_actor_owner_id FOREIGN KEY (actor_owner_id) REFERENCES owner_identity (id);

ALTER TABLE stock_movement DROP FOREIGN KEY fk_stock_movement_actor_owner_id;
ALTER TABLE stock_movement
  ADD CONSTRAINT fk_stock_movement_actor_owner_id FOREIGN KEY (actor_owner_id) REFERENCES owner_identity (id);

ALTER TABLE payment DROP FOREIGN KEY fk_payment_owner_id;
ALTER TABLE payment
  ADD CONSTRAINT fk_payment_owner_id FOREIGN KEY (owner_id) REFERENCES owner_identity (id);

ALTER TABLE entitlement DROP FOREIGN KEY fk_entitlement_owner_id;
ALTER TABLE entitlement
  ADD CONSTRAINT fk_entitlement_owner_id FOREIGN KEY (owner_id) REFERENCES owner_identity (id);

ALTER TABLE notification DROP FOREIGN KEY fk_notification_owner_id;
ALTER TABLE notification
  ADD CONSTRAINT fk_notification_owner_id FOREIGN KEY (owner_id) REFERENCES owner_identity (id);

ALTER TABLE owner_post DROP FOREIGN KEY fk_owner_post_owner_id;
ALTER TABLE owner_post
  ADD CONSTRAINT fk_owner_post_owner_id FOREIGN KEY (owner_id) REFERENCES owner_identity (id);

ALTER TABLE owner_post_comment DROP FOREIGN KEY fk_owner_post_comment_owner_id;
ALTER TABLE owner_post_comment
  ADD CONSTRAINT fk_owner_post_comment_owner_id FOREIGN KEY (owner_id) REFERENCES owner_identity (id);

ALTER TABLE handover_post DROP FOREIGN KEY fk_handover_post_owner;
ALTER TABLE handover_post
  ADD CONSTRAINT fk_handover_post_owner FOREIGN KEY (author_owner_id) REFERENCES owner_identity (id);

ALTER TABLE handover_post DROP FOREIGN KEY fk_handover_post_deleted_by_owner;
ALTER TABLE handover_post
  ADD CONSTRAINT fk_handover_post_deleted_by_owner FOREIGN KEY (deleted_by_owner_id) REFERENCES owner_identity (id);

ALTER TABLE handover_post_comment DROP FOREIGN KEY fk_handover_comment_owner;
ALTER TABLE handover_post_comment
  ADD CONSTRAINT fk_handover_comment_owner FOREIGN KEY (author_owner_id) REFERENCES owner_identity (id);

ALTER TABLE handover_post_comment DROP FOREIGN KEY fk_handover_comment_deleted_by_owner;
ALTER TABLE handover_post_comment
  ADD CONSTRAINT fk_handover_comment_deleted_by_owner FOREIGN KEY (deleted_by_owner_id) REFERENCES owner_identity (id);

ALTER TABLE owner_social_identity DROP FOREIGN KEY fk_owner_social_identity_owner_id;

ALTER TABLE owner
  MODIFY COLUMN id BIGINT NOT NULL,
  ADD CONSTRAINT fk_owner_identity FOREIGN KEY (id) REFERENCES owner_identity (id);

ALTER TABLE owner_social_identity
  ADD CONSTRAINT fk_owner_social_identity_owner_id FOREIGN KEY (owner_id) REFERENCES owner (id);

CREATE TABLE owner_withdrawal (
    owner_id BIGINT NOT NULL PRIMARY KEY,
    email VARCHAR(254) NOT NULL,
    display_name VARCHAR(100) NOT NULL,
    signup_method VARCHAR(32) NOT NULL,
    withdrawn_at DATETIME(6) NOT NULL,
    CONSTRAINT fk_owner_withdrawal_owner FOREIGN KEY (owner_id) REFERENCES owner_identity (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
