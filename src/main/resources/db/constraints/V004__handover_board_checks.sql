ALTER TABLE handover_post ADD CONSTRAINT ck_handover_post_author
  CHECK ((author_owner_id IS NULL) <> (author_staff_id IS NULL));
ALTER TABLE handover_post_comment ADD CONSTRAINT ck_handover_comment_author
  CHECK ((author_owner_id IS NULL) <> (author_staff_id IS NULL));
ALTER TABLE handover_post ADD CONSTRAINT ck_handover_post_category
  CHECK (category IN ('GENERAL', 'INVENTORY', 'FACILITY', 'CUSTOMER_SERVICE'));
