-- 기존 DB에 한 번 적용한다. 공통 제약 V005 적용 및 Hibernate validate보다 먼저 실행한다.
ALTER TABLE owner ADD COLUMN preferred_language VARCHAR(5) NULL DEFAULT 'ko';
ALTER TABLE staff ADD COLUMN preferred_language VARCHAR(5) NULL DEFAULT 'ko';
UPDATE owner SET preferred_language='ko' WHERE preferred_language IS NULL;
UPDATE staff SET preferred_language='ko' WHERE preferred_language IS NULL;
ALTER TABLE owner MODIFY COLUMN preferred_language VARCHAR(5) NOT NULL DEFAULT 'ko';
ALTER TABLE staff MODIFY COLUMN preferred_language VARCHAR(5) NOT NULL DEFAULT 'ko';
