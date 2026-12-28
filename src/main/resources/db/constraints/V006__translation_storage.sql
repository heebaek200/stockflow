ALTER TABLE owner_post ADD CONSTRAINT ck_owner_post_translation_version CHECK (translation_source_version > 0);
ALTER TABLE owner_post_comment ADD CONSTRAINT ck_owner_comment_translation_version CHECK (translation_source_version > 0);
ALTER TABLE handover_post ADD CONSTRAINT ck_handover_post_translation_version CHECK (translation_source_version > 0);
ALTER TABLE handover_post_comment ADD CONSTRAINT ck_handover_comment_translation_version CHECK (translation_source_version > 0);
ALTER TABLE item ADD CONSTRAINT ck_item_translation_version CHECK (translation_source_version > 0);
ALTER TABLE translation_entry ADD CONSTRAINT ck_translation_resource_field CHECK (
  (resource_type IN ('OWNER_POST','HANDOVER_POST') AND field_name IN ('title','content'))
  OR (resource_type IN ('OWNER_COMMENT','HANDOVER_COMMENT') AND field_name = 'content')
  OR (resource_type = 'ITEM' AND field_name = 'name'));
ALTER TABLE translation_entry ADD CONSTRAINT ck_translation_language CHECK (target_language IN ('en','ja','zh-CN'));
ALTER TABLE translation_entry ADD CONSTRAINT ck_translation_status CHECK (status IN ('PENDING','PROCESSING','COMPLETED','FAILED','INVALID'));
ALTER TABLE translation_entry ADD CONSTRAINT ck_translation_requester CHECK (requested_by_type IN ('OWNER','STAFF') AND requested_by_id > 0);
ALTER TABLE translation_entry ADD CONSTRAINT ck_translation_versions CHECK (resource_id > 0 AND source_version > 0 AND fence >= 0 AND attempt_count >= 0);
ALTER TABLE translation_cleanup_lease ADD CONSTRAINT ck_translation_cleanup_fence CHECK (fence >= 0);
