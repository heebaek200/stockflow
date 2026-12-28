ALTER TABLE owner ADD CONSTRAINT ck_owner_preferred_language
  CHECK (HEX(preferred_language) IN ('6B6F','656E','6A61','7A682D434E'));
ALTER TABLE staff ADD CONSTRAINT ck_staff_preferred_language
  CHECK (HEX(preferred_language) IN ('6B6F','656E','6A61','7A682D434E'));
