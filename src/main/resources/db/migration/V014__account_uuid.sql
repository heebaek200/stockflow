-- 기존 행에는 각각 UUID를 채운 뒤 신규 행의 기본값과 제약을 적용한다.
ALTER TABLE owner ADD COLUMN account_uuid VARCHAR(36) NULL;
UPDATE owner SET account_uuid = UUID() WHERE account_uuid IS NULL;
ALTER TABLE owner MODIFY COLUMN account_uuid VARCHAR(36) NOT NULL DEFAULT (UUID()), ADD UNIQUE (account_uuid);

ALTER TABLE staff ADD COLUMN account_uuid VARCHAR(36) NULL;
UPDATE staff SET account_uuid = UUID() WHERE account_uuid IS NULL;
ALTER TABLE staff MODIFY COLUMN account_uuid VARCHAR(36) NOT NULL DEFAULT (UUID()), ADD UNIQUE (account_uuid);
