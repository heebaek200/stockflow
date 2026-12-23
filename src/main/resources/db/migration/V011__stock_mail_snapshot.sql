ALTER TABLE email_delivery
  ADD COLUMN stock_item_name VARCHAR(150) NULL
  , ADD COLUMN stock_quantity BIGINT NULL
  , ADD COLUMN stock_threshold BIGINT NULL
  , ADD COLUMN stock_base_unit VARCHAR(32) NULL;
