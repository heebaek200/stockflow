ALTER TABLE owner_post ADD CONSTRAINT ck_owner_post_category
  CHECK (category IN ('QUESTION', 'INFO', 'FREE'));
