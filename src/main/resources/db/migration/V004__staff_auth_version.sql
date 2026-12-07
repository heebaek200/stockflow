-- 기존 DB는 새 애플리케이션 배포 전에 적용한다. 기존 STAFF 세션은 버전 누락으로 재로그인해야 한다.
ALTER TABLE staff ADD COLUMN auth_version BIGINT NOT NULL DEFAULT 0;
