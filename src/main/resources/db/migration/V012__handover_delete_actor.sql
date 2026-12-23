ALTER TABLE handover_post
  ADD COLUMN deleted_by_owner_id BIGINT NULL
  , ADD CONSTRAINT fk_handover_post_deleted_by_owner FOREIGN KEY (deleted_by_owner_id) REFERENCES owner(id);

ALTER TABLE handover_post_comment
  ADD COLUMN deleted_by_owner_id BIGINT NULL
  , ADD CONSTRAINT fk_handover_comment_deleted_by_owner FOREIGN KEY (deleted_by_owner_id) REFERENCES owner(id);
