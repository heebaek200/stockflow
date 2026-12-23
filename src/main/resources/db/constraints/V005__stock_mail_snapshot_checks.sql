ALTER TABLE email_delivery ADD CONSTRAINT ck_email_delivery_stock_snapshot
  CHECK (
    (stock_item_name IS NULL
     AND stock_quantity IS NULL
     AND stock_threshold IS NULL
     AND stock_base_unit IS NULL)
    OR (stock_item_name IS NOT NULL
        AND stock_quantity IS NOT NULL
        AND stock_quantity >= 0
        AND stock_threshold IS NOT NULL
        AND stock_threshold >= 0
        AND stock_base_unit IS NOT NULL
        AND HEX(stock_base_unit) IN (HEX('EA'), HEX('G'), HEX('ML')))
  );
