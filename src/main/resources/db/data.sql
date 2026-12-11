-- 개발 데이터는 스키마 준비 후 이 파일을 명시적으로 실행한다.
SET @now = UTC_TIMESTAMP(6);

START TRANSACTION;

INSERT INTO owner (email, signup_method, password_hash, display_name,
                   pending_payment_id, pending_refund_id, created_at, updated_at)
SELECT 'demo@example.test',
       'EMAIL',
       '$2a$10$8p3CRjL35Cmn5yEhf4yphOzw3Kubf9CkOGKA6KExdwJDgiF.bBLda',
       'Issue 33 점주',
       NULL, NULL, @now, @now
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM owner WHERE email = 'demo@example.test');

SET @owner_id = (SELECT id FROM owner WHERE email = 'demo@example.test' ORDER BY id LIMIT 1);

INSERT INTO store (owner_id, name, area_code, sales_band, size_band,
                   stock_alert_time, stock_header_enabled, stock_email_enabled,
                   created_at, updated_at)
SELECT @owner_id, '해운대점',
       'SIM_BUSAN_HAEUNDAE', 'TIER_MID', 'MEDIUM_STANDARD',
       '09:00:00', TRUE, TRUE, @now, @now
FROM DUAL
WHERE @owner_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM store WHERE owner_id = @owner_id AND name = '해운대점');

INSERT INTO store (owner_id, name, area_code, sales_band, size_band,
                   stock_alert_time, stock_header_enabled, stock_email_enabled,
                   created_at, updated_at)
SELECT @owner_id, '광안리점', NULL, NULL, NULL,
       '09:00:00', TRUE, TRUE, @now, @now
FROM DUAL
WHERE @owner_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM store WHERE owner_id = @owner_id AND name = '광안리점');

-- 점원 업무 화면 확인용 계정: staff1 / 12345678
INSERT INTO staff (owner_id, login_id, password_hash, display_name, created_at, updated_at)
SELECT @owner_id, 'staff1',
       '$2a$10$8p3CRjL35Cmn5yEhf4yphOzw3Kubf9CkOGKA6KExdwJDgiF.bBLda',
       'Issue 36 점원', @now, @now
FROM DUAL
WHERE @owner_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM staff WHERE login_id = 'staff1');

SET @staff_id = (SELECT id FROM staff WHERE owner_id = @owner_id AND login_id = 'staff1' ORDER BY id LIMIT 1);
SET @staff_store_id = (
    SELECT id FROM store
    WHERE owner_id = @owner_id AND name = '해운대점'
    ORDER BY id DESC LIMIT 1
);

INSERT INTO staff_assignment
    (staff_id, store_id, can_view_dashboard, can_correct_receipt, created_at, updated_at)
SELECT @staff_id, @staff_store_id, FALSE, FALSE, @now, @now
FROM DUAL
WHERE @staff_id IS NOT NULL
  AND @staff_store_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM staff_assignment WHERE staff_id = @staff_id);

SET @assignment_created = ROW_COUNT();
SET @staff_assignment_id = (SELECT id FROM staff_assignment WHERE staff_id = @staff_id ORDER BY id LIMIT 1);

INSERT INTO staff_assignment_event
    (assignment_id, occurred_at, actor_type, actor_owner_id, actor_staff_id,
     previous_permissions, current_permissions)
SELECT @staff_assignment_id, @now, 'OWNER', @owner_id, NULL, NULL,
       JSON_OBJECT('assignmentActive', TRUE, 'canViewDashboard', FALSE, 'canCorrectReceipt', FALSE)
FROM DUAL
WHERE @assignment_created = 1;

INSERT INTO payment (owner_id, provider_code, request_key, merchant_order_id, provider_payment_id,
                     amount, status, failure_code, requested_at, approved_at)
SELECT @owner_id, 'KAKAOPAY',
       'LOCAL-ISSUE33-SEED-01', 'LOCAL-ISSUE33-ORDER-01', 'LOCAL-ISSUE33-PG-01',
       9900, 'APPROVED', NULL, @now, @now
FROM DUAL
WHERE @owner_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM payment WHERE owner_id = @owner_id AND request_key = 'LOCAL-ISSUE33-SEED-01');

SET @payment_id = (
    SELECT id FROM payment
    WHERE owner_id = @owner_id AND request_key = 'LOCAL-ISSUE33-SEED-01'
    ORDER BY id LIMIT 1
);

INSERT INTO entitlement (owner_id, payment_id, acquired_at, starts_at, expires_at)
SELECT @owner_id, @payment_id, @now, @now, DATE_ADD(@now, INTERVAL 30 DAY)
FROM DUAL
WHERE @payment_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM entitlement WHERE payment_id = @payment_id);

COMMIT;

SELECT o.id         AS owner_id,
       o.email,
       s.id         AS store_id,
       s.name       AS store_name,
       e.expires_at AS entitlement_expires_at
FROM owner o
         JOIN store s ON s.owner_id = o.id
         JOIN entitlement e ON e.owner_id = o.id
WHERE o.email = 'demo@example.test'
ORDER BY s.id;

SELECT st.id AS staff_id,
       st.login_id,
       st.display_name,
       sa.store_id,
       sa.can_view_dashboard,
       sa.can_correct_receipt
FROM staff st
         JOIN staff_assignment sa ON sa.staff_id = st.id
WHERE st.login_id = 'staff1';
