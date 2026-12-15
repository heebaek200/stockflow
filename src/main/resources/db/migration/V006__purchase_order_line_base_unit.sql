-- 기존 DB는 새 애플리케이션 배포 전에 한 번 적용한다.
-- 과거 저장 단위를 추정할 수 없으므로 기존 행은 NULL로 유지한다.
ALTER TABLE purchase_order_line ADD COLUMN base_unit VARCHAR(32) NULL;
ALTER TABLE purchase_order_line ADD CONSTRAINT ck_purchase_order_line_base_unit
  CHECK (base_unit IS NULL OR base_unit IN ('EA', 'G', 'ML'));
