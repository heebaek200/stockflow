-- 기존 데이터와 마이그레이션 이력을 유지하며 인수인계 테이블을 추가한다.
CREATE TABLE handover_post (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    store_id BIGINT NOT NULL,
    author_owner_id BIGINT NULL,
    author_staff_id BIGINT NULL,
    category VARCHAR(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL,
    title VARCHAR(100) NOT NULL,
    content VARCHAR(5000) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted_at DATETIME(6) NULL,
    CONSTRAINT fk_handover_post_store FOREIGN KEY (store_id) REFERENCES store(id),
    CONSTRAINT fk_handover_post_owner FOREIGN KEY (author_owner_id) REFERENCES owner(id),
    CONSTRAINT fk_handover_post_staff FOREIGN KEY (author_staff_id) REFERENCES staff(id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE handover_post_comment (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    handover_post_id BIGINT NOT NULL,
    author_owner_id BIGINT NULL,
    author_staff_id BIGINT NULL,
    content VARCHAR(500) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    deleted_at DATETIME(6) NULL,
    CONSTRAINT fk_handover_comment_post FOREIGN KEY (handover_post_id) REFERENCES handover_post(id),
    CONSTRAINT fk_handover_comment_owner FOREIGN KEY (author_owner_id) REFERENCES owner(id),
    CONSTRAINT fk_handover_comment_staff FOREIGN KEY (author_staff_id) REFERENCES staff(id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
