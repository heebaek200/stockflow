ALTER TABLE purchase_order_line ADD CONSTRAINT ck_purchase_order_line_base_unit
  CHECK (base_unit IS NULL OR base_unit IN ('EA', 'G', 'ML'));
