ALTER TABLE stock_deduction_request
    ADD CONSTRAINT ck_stock_deduction_request_api_type
        CHECK (api_type IN ('SALES', 'ISSUES'));