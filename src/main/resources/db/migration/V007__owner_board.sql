-- 기존 DB에는 배포 전에 적용한다. PK·FK 지원 인덱스 외 성능 인덱스는 추가하지 않는다.
CREATE TABLE owner_post (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    category VARCHAR(32) NOT NULL,
    title VARCHAR(100) NOT NULL,
    content VARCHAR(5000) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted_at DATETIME(6) NULL,
    CONSTRAINT fk_owner_post_owner_id FOREIGN KEY (owner_id) REFERENCES owner (id)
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
    CONSTRAINT fk_owner_post_comment_owner_id FOREIGN KEY (owner_id) REFERENCES owner (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

ALTER TABLE owner_post ADD CONSTRAINT ck_owner_post_category
  CHECK (category IN ('QUESTION', 'INFO', 'FREE'));

