-- V007 적용 후 한 번 실행한다. MySQL 8.4는 brd2 추가 시 자동 생성한 FK 인덱스를
-- 대체할 수 있어 같은 이름으로 명시적 RENAME을 함께 지정해 단일 열 인덱스를 유지한다.
ALTER TABLE owner_post
    RENAME INDEX fk_owner_post_owner_id TO fk_owner_post_owner_id,
    ADD INDEX brd1 (deleted_at, created_at, id),
    ADD INDEX brd2 (owner_id, deleted_at, created_at, id),
    ADD INDEX brd3 (deleted_at, title);
