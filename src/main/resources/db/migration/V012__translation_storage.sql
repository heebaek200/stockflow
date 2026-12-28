-- 기존 데이터와 참조를 보존한다. 공통 제약 V006 및 Hibernate validate 전에 한 번 적용한다.
ALTER TABLE owner_post ADD COLUMN translation_source_version BIGINT NOT NULL DEFAULT 1;
ALTER TABLE owner_post_comment ADD COLUMN translation_source_version BIGINT NOT NULL DEFAULT 1;
ALTER TABLE handover_post ADD COLUMN translation_source_version BIGINT NOT NULL DEFAULT 1;
ALTER TABLE handover_post_comment ADD COLUMN translation_source_version BIGINT NOT NULL DEFAULT 1;
ALTER TABLE item ADD COLUMN translation_source_version BIGINT NOT NULL DEFAULT 1;

CREATE TABLE translation_entry (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    resource_type VARCHAR(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL,
    resource_id BIGINT NOT NULL,
    field_name VARCHAR(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL,
    source_version BIGINT NOT NULL,
    target_language VARCHAR(5) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL,
    policy_version VARCHAR(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL,
    requested_by_type VARCHAR(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL,
    requested_by_id BIGINT NOT NULL,
    status VARCHAR(16) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL,
    translated_text TEXT NULL,
    lease_owner VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NULL,
    fence BIGINT NOT NULL DEFAULT 0,
    lease_until DATETIME(6) NULL,
    attempt_count INT NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(6) NULL,
    failure_code VARCHAR(64) NULL,
    invalidated_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT uq_translation_source UNIQUE(resource_type,resource_id,field_name,source_version,target_language,policy_version),
    INDEX idx_translation_retry(status,next_attempt_at,lease_until),
    INDEX idx_translation_invalidated(invalidated_at,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE translation_cleanup_lease (
    job_key VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL PRIMARY KEY,
    lease_owner VARCHAR(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NULL,
    fence BIGINT NOT NULL DEFAULT 0,
    lease_until DATETIME(6) NULL,
    last_completed_at DATETIME(6) NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
