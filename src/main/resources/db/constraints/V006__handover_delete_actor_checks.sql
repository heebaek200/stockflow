ALTER TABLE handover_post
  ADD CONSTRAINT ck_handover_post_delete_actor
  CHECK (deleted_by_owner_id IS NULL OR deleted_at IS NOT NULL);

ALTER TABLE handover_post_comment
  ADD CONSTRAINT ck_handover_comment_delete_actor
  CHECK (deleted_by_owner_id IS NULL OR deleted_at IS NOT NULL);
