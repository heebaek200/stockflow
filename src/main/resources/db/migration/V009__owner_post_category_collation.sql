-- V007·V008 적용 DB에서 실행한다. 기존 행도 새 콜레이션으로 검사하도록
-- 한 ALTER에서 CHECK를 다시 만든다. 위반 시 적용을 중단하고 해당 행을 보고한다.
-- SELECT id, category FROM owner_post
-- WHERE category COLLATE utf8mb4_0900_bin NOT IN ('QUESTION', 'INFO', 'FREE');
ALTER TABLE owner_post
    DROP CHECK ck_owner_post_category,
    MODIFY COLUMN category VARCHAR(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_bin NOT NULL,
    ADD CONSTRAINT ck_owner_post_category CHECK (category IN ('QUESTION', 'INFO', 'FREE'));
