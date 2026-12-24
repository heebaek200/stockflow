-- MySQL 8.4 전용. 별도 연결에서 환경과 테스트 계정 7세트를 먼저 지정한다(문서 docs/qa/README.md).
-- 실행 중인 트랜잭션이 없는 연결을 사용한다. 임시 적재 루틴의 DDL은 업무 트랜잭션 밖에서 실행한다.
SET NAMES utf8mb4;

DELIMITER $$
-- 프로시저 DDL은 롤백할 수 없다. 대상과 이전 실행에서 남은 적재 루틴의 표식을 먼저 확인한다.
SET @sf88_target_ok = COALESCE(
    CAST(@sf88_environment AS BINARY) IN ('local', 'ci', 'dev', 'demo')
    AND CAST(DATABASE() AS BINARY) = CAST(@sf88_database AS BINARY)
  , FALSE
)$$
SET @sf88_routine_ok = NOT EXISTS (
    SELECT 1
      FROM information_schema.routines
     WHERE routine_schema = DATABASE()
       AND routine_type = 'PROCEDURE'
       AND routine_name = 'stockflow_seed_demo_88'
       AND NOT (CAST(routine_comment AS BINARY) <=> 'StockFlow demo seed #88 v1')
)$$
CREATE TEMPORARY TABLE sf88_preflight (
    CONSTRAINT chk_sf88_environment_database CHECK (target_ok = 1)
  , CONSTRAINT chk_sf88_procedure_conflict   CHECK (routine_ok = 1)
)
AS SELECT @sf88_target_ok AS target_ok, @sf88_routine_ok AS routine_ok$$
DROP TEMPORARY TABLE IF EXISTS sf88_preflight$$

-- 오류 후에도 다음 문장을 실행하는 클라이언트에서는 DDL과 기존 프로시저 호출을 모두 차단한다.
SET @sf88_read_only = @@SESSION.transaction_read_only$$
SET @sf88_allowed = @sf88_target_ok AND @sf88_routine_ok AND NOT @sf88_read_only$$
SET SESSION transaction_read_only = IF(@sf88_allowed, @sf88_read_only, TRUE)$$
DROP PROCEDURE IF EXISTS stockflow_seed_demo_88$$
CREATE PROCEDURE stockflow_seed_demo_88()
COMMENT 'StockFlow demo seed #88 v1'
SQL SECURITY INVOKER
seed: BEGIN
    DECLARE v_today DATE DEFAULT DATE(UTC_TIMESTAMP() + INTERVAL 9 HOUR);
    DECLARE v_years INT DEFAULT DATEDIFF(v_today, v_today - INTERVAL 3 YEAR);
    DECLARE v_marker_count INT;
    DECLARE v_second_provider VARCHAR(32) DEFAULT 'TOSS_PAY';

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        DROP TEMPORARY TABLE IF EXISTS sf88_account, sf88_store, sf88_item, sf88_day, sf88_usage
                                     , sf88_supply, sf88_event, sf88_ledger;
        RESIGNAL;
    END;

    IF COALESCE(@sf88_environment, '') NOT IN ('local', 'ci', 'dev', 'demo')
       OR NOT (DATABASE() <=> @sf88_database) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Confirm the non-production environment and database';
    END IF;

    START TRANSACTION;

    -- 하나의 트랜잭션으로 저장한 일곱 결제·이용권 쌍이 적재 완료 표식이다.
    -- 시연 중 변경할 수 있는 잔량, 매장명, 권한이나 비밀번호를 재실행 판정에 쓰지 않는다.
    SELECT COUNT(*)
      INTO v_marker_count
      FROM payment p
      JOIN entitlement e ON e.payment_id = p.id AND e.owner_id = p.owner_id
     WHERE p.owner_id BETWEEN 880001 AND 880007
       AND p.merchant_order_id = CONCAT('sf88-v1-plan-', p.owner_id, '-0')
       AND p.request_key = CONCAT('sf88-v1-request-', p.owner_id, '-0')
       AND p.provider_payment_id = CONCAT('sf88-v1-approved-', p.owner_id, '-0');

    IF v_marker_count = 7 THEN
        COMMIT;
        LEAVE seed;
    ELSEIF v_marker_count <> 0 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Incomplete demo payment markers';
    END IF;

    -- 실제 주소와 BCrypt 해시는 세션에서만 전달받는다. 평문 비밀번호는 SQL에 넣지 않는다.
    IF COALESCE(JSON_TYPE(@sf88_accounts), '') <> 'ARRAY' OR JSON_LENGTH(@sf88_accounts) <> 7 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Expected seven demo account sets';
    END IF;
    CREATE TEMPORARY TABLE sf88_account AS
    SELECT 880000 + a.seq AS owner_id
         , LOWER(TRIM(a.email)) AS email
         , a.owner_hash
         , a.view_id
         , a.view_hash
         , a.receipt_id
         , a.receipt_hash
      FROM JSON_TABLE(@sf88_accounts, '$[*]' COLUMNS (
               seq          FOR ORDINALITY
             , email        VARCHAR(512) PATH '$.email'        ERROR ON EMPTY ERROR ON ERROR
             , owner_hash   VARCHAR(255) PATH '$.owner_hash'   ERROR ON EMPTY ERROR ON ERROR
             , view_id      VARCHAR(128) PATH '$.view_id'      ERROR ON EMPTY ERROR ON ERROR
             , view_hash    VARCHAR(255) PATH '$.view_hash'    ERROR ON EMPTY ERROR ON ERROR
             , receipt_id   VARCHAR(128) PATH '$.receipt_id'   ERROR ON EMPTY ERROR ON ERROR
             , receipt_hash VARCHAR(255) PATH '$.receipt_hash' ERROR ON EMPTY ERROR ON ERROR
           )) a;

    IF EXISTS (
        SELECT 1
          FROM sf88_account
         WHERE NOT COALESCE(email REGEXP '^[^@[:space:]]+@[^@[:space:]]+[.][^@[:space:]]+$'
                       AND CHAR_LENGTH(email) <= 254
                       AND CHAR_LENGTH(TRIM(view_id)) BETWEEN 1 AND 64
                       AND CHAR_LENGTH(TRIM(receipt_id)) BETWEEN 1 AND 64
                       AND owner_hash REGEXP '^[$]2[aby][$][0-9]{2}[$][./A-Za-z0-9]{53}$'
                       AND view_hash REGEXP '^[$]2[aby][$][0-9]{2}[$][./A-Za-z0-9]{53}$'
                       AND receipt_hash REGEXP '^[$]2[aby][$][0-9]{2}[$][./A-Za-z0-9]{53}$', FALSE)
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Invalid demo email, login ID or BCrypt hash';
    END IF;

    -- 계정 1~5번은 개인용, 6~7번은 공통 시연용이다. 매장 번호는 상권 품목 매핑과 일치시킨다.
    CREATE TEMPORARY TABLE sf88_store (
        store_no      INT          NOT NULL PRIMARY KEY
      , owner_id      BIGINT       NOT NULL
      , name          VARCHAR(100) NOT NULL
      , history_days  INT          NOT NULL
      , profile_no    INT          NOT NULL
      , staff_store   BOOLEAN      NOT NULL
    );
    INSERT INTO sf88_store (store_no, owner_id, name, history_days, profile_no, staff_store)
    VALUES ( 1, 880006, '전포 새봄점',     0,       2, TRUE)
         , ( 2, 880007, '전포 로스터리',   v_years, 2, TRUE)
         , ( 3, 880007, '전포 베이커리',   v_years, 3, FALSE)
         , ( 4, 880001, '나루 골목점',    0,       1, FALSE)
         , ( 5, 880001, '나루 본점',      60,      2, TRUE)
         , ( 6, 880002, '여울 정원점',    0,       2, FALSE)
         , ( 7, 880002, '여울 본점',      60,      3, TRUE)
         , ( 8, 880003, '노을 테라스점',  0,       3, FALSE)
         , ( 9, 880003, '노을 본점',      60,      1, TRUE)
         , (10, 880004, '오후 산책점',    0,       1, FALSE)
         , (11, 880004, '오후 본점',      60,      2, TRUE)
         , (12, 880005, '모래 공방점',    0,       2, FALSE)
         , (13, 880005, '모래 본점',      60,      3, TRUE);

    -- 전포1동 가상 레시피 V1. 30일 표본은 집계 후 버리고 세 매출·규모 조합별 4행만 남긴다.
    INSERT INTO area_usage_reference (
        id, area_code, sales_band, size_band, item_key, base_unit
      , period_start, period_end, average_daily_usage, source_key, is_synthetic
    )
    WITH RECURSIVE sample_day AS (
        SELECT DATE '2026-11-01' AS d
        UNION ALL
        SELECT d + INTERVAL 1 DAY FROM sample_day WHERE d < DATE '2026-11-30'
    )
    , profile (n, sales, size_name, cups, takeout) AS (
        SELECT 1, 'TIER_LOW',  'SMALL_TAKEOUT',   80, 0.90
        UNION ALL SELECT 2, 'TIER_MID',  'MEDIUM_STANDARD', 180, 0.65
        UNION ALL SELECT 3, 'TIER_HIGH', 'LARGE_BAKERY',   350, 0.45
    )
    , recipe (n, item_key, unit, share, amount, loss) AS (
        SELECT 1, 'BEAN_ESPRESSO', 'G', 0.85, 20, 0.08
        UNION ALL SELECT 2, 'MILK_WHITE',       'ML', 0.40, 200, 0.05
        UNION ALL SELECT 3, 'SYRUP_VANILLA',    'ML', 0.10,  25, 0.03
        UNION ALL SELECT 4, 'CUP_TAKEOUT_14OZ', 'EA', NULL,   1, 0.02
    )
    SELECT 880000 + p.n * 10 + r.n
         , 'SIM_BUSAN_JEONPO1', p.sales, p.size_name, r.item_key, r.unit
         , MIN(s.d), MAX(s.d)
         , ROUND(AVG(p.cups * COALESCE(r.share, p.takeout) * r.amount * (1 + r.loss)), 1)
         , 'SYNTHETIC_JEONPO1_RECIPE_V1', TRUE
      FROM profile p
     CROSS JOIN recipe r
     CROSS JOIN sample_day s
     GROUP BY p.n, p.sales, p.size_name, r.n, r.item_key, r.unit;

    INSERT INTO owner_identity (id)
    SELECT owner_id FROM sf88_account;

    INSERT INTO owner (id, email, signup_method, password_hash, display_name, created_at, updated_at)
    SELECT a.owner_id, a.email, 'EMAIL', a.owner_hash
         , ELT(a.owner_id - 880000, '나루', '여울', '노을', '오후', '모래', '새봄', '전포')
         , created_at, created_at
      FROM sf88_account a
      JOIN (
            SELECT owner_id, v_today - INTERVAL (MAX(history_days) + 35) DAY AS created_at
              FROM sf88_store
             GROUP BY owner_id
           ) s ON s.owner_id = a.owner_id;

    INSERT INTO store (
        id, owner_id, name, area_code, sales_band, size_band
      , stock_alert_time, stock_header_enabled, stock_email_enabled, created_at, updated_at
    )
    SELECT 880000 + s.store_no, s.owner_id, s.name, r.area_code, r.sales_band, r.size_band
         , '09:00:00', TRUE, FALSE
         , v_today - INTERVAL (s.history_days + 1) DAY
         , v_today - INTERVAL (s.history_days + 1) DAY
      FROM sf88_store s
      JOIN area_usage_reference r ON r.id = 880001 + s.profile_no * 10;

    INSERT INTO staff (id, owner_id, login_id, password_hash, display_name, created_at, updated_at)
    SELECT a.owner_id * 10 + role_no, a.owner_id
         , IF(role_no = 1, a.view_id, a.receipt_id)
         , IF(role_no = 1, a.view_hash, a.receipt_hash)
         , IF(role_no = 1, '대시보드 담당', '입고 정정 담당')
         , s.created_at, s.created_at
      FROM sf88_account a
      JOIN sf88_store d ON d.owner_id = a.owner_id AND d.staff_store
      JOIN store s ON s.id = 880000 + d.store_no
     CROSS JOIN (SELECT 1 AS role_no UNION ALL SELECT 2) roleset;

    INSERT INTO staff_assignment (
        id, staff_id, store_id, can_view_dashboard, can_correct_receipt, created_at, updated_at
    )
    SELECT a.id, a.id, 880000 + s.store_no, MOD(a.id, 10) = 1, MOD(a.id, 10) = 2
         , a.created_at, a.created_at
      FROM sf88_store s
      JOIN staff a ON a.owner_id = s.owner_id
     WHERE s.staff_store;

    INSERT INTO staff_assignment_event (
        assignment_id, occurred_at, actor_type, actor_owner_id, current_permissions
    )
    SELECT a.id, a.created_at, 'OWNER', s.owner_id
         , JSON_OBJECT('assignmentActive', TRUE
                     , 'canViewDashboard', a.can_view_dashboard = 1
                     , 'canCorrectReceipt', a.can_correct_receipt = 1)
      FROM staff_assignment a
      JOIN sf88_store s ON a.store_id = 880000 + s.store_no;

    INSERT INTO store_onboarding_step (store_id, step_code, completed_at, created_at, updated_at)
    SELECT s.id, t.code, s.created_at, s.created_at, s.created_at
      FROM sf88_store d
      JOIN store s ON s.id = 880000 + d.store_no
     CROSS JOIN (
            SELECT 'STORE_REGISTRATION' AS code
            UNION ALL SELECT 'ITEM_SETUP'
            UNION ALL SELECT 'INITIAL_STOCK'
            UNION ALL SELECT 'REORDER_SETTINGS'
            UNION ALL SELECT 'ALERT_SETTINGS'
           ) t;

    INSERT INTO supplier (id, owner_id, name, created_at, updated_at)
    SELECT o.id, o.id, CONCAT(o.display_name, ' 커피유통'), o.created_at, o.created_at
      FROM owner o
      JOIN sf88_account a ON a.owner_id = o.id;

    -- 영업일은 한국 날짜, 시각은 UTC다. 품목 등록 전의 마감일은 추천 표본에 포함되지 않는다.
    CREATE TEMPORARY TABLE sf88_item AS
    WITH catalog (code, name, unit, price, daily, new_days) AS (
        SELECT 1, '에스프레소 원두', 'G', NULL, 3305, 7
        UNION ALL SELECT 2, '흰 우유',      'ML', NULL, 15120, 6
        UNION ALL SELECT 3, '바닐라 시럽',  'ML', NULL,   464, 7
        UNION ALL SELECT 4, '테이크아웃 컵', 'EA', NULL,   119, 0
        UNION ALL SELECT 5, '말차 파우더',   'G',  NULL,   135, 0
        UNION ALL SELECT 6, '드립백',        'EA', 2500,    17, 0
        UNION ALL SELECT 7, '버터 쿠키',     'EA', 3200,    24, 0
        UNION ALL SELECT 8, '레몬 파운드',   'EA', 4500,    11, 0
    )
    -- 원두·우유·시럽의 신규 공급분(9~11)은 기존 품목(1~3)과 용도·단위·상권 자료가 같다.
    SELECT 880000 + s.store_no * 100 + c.code + v.code_offset AS item_id
         , 880000 + s.store_no * 100 + c.code AS base_item_id
         , 880000 + s.store_no AS store_id
         , s.owner_id, c.code + v.code_offset AS code
         , IF(v.code_offset = 0, c.name, CONCAT(c.name, '(신규 공급분)')) AS name
         , c.unit, c.price, c.new_days
         , ROUND(c.daily * ELT(s.profile_no, 0.50, 1.00, 1.80)) AS daily
         , IF(v.code_offset = 0, s.history_days, c.new_days) AS age_days
      FROM sf88_store s
     CROSS JOIN catalog c
      JOIN (SELECT 0 AS code_offset UNION ALL SELECT 8) v
        ON v.code_offset = 0 OR (s.history_days > 0 AND c.new_days > 0);

    INSERT INTO item (
        id, store_id, name, base_unit, item_kind, default_sale_unit_price
      , shortage_threshold, overstock_threshold, created_at, updated_at
    )
    SELECT item_id, store_id, name, unit, IF(price IS NULL, 'INGREDIENT', 'RETAIL'), price
         , IF(code >= 9, daily, daily * 2), daily * 12
         , v_today - INTERVAL age_days DAY - INTERVAL 9 HOUR
         , v_today - INTERVAL age_days DAY - INTERVAL 9 HOUR
      FROM sf88_item;

    INSERT INTO item_reorder_setting (
        item_id, lookback_days, coverage_days, lead_time_days, shelf_life_days
      , forecast_basis, safety_stock_basis, safety_stock_rate, minimum_order_quantity
      , order_multiple, created_at, updated_at
    )
    SELECT i.id, IF(d.code IN (3, 4, 11), 56, 28)
         , CASE WHEN d.code IN (2, 10) THEN 3 WHEN d.code IN (3, 4, 11) THEN 14 ELSE 7 END
         , 2, IF(d.code IN (2, 10), 5, NULL), 'DAILY_AVERAGE'
         , IF(d.code IN (3, 4, 11), 'LEAD_TIME_CONSUMPTION_PERCENT', 'DAILY_CONSUMPTION_PERCENT')
         , CASE WHEN d.code IN (2, 10) THEN 0.25 WHEN d.code IN (3, 4, 11) THEN 0.75 ELSE 0.40 END
         , 1, IF(d.unit = 'EA', 1, 100), i.created_at, i.created_at
      FROM item i
      JOIN sf88_item d ON d.item_id = i.id;

    -- 두 자리 수와 100일 단위 묶음으로 윤일을 포함한 3년을 생성한다.
    CREATE TEMPORARY TABLE sf88_day AS
    WITH RECURSIVE seq (n) AS (
        SELECT 0
        UNION ALL SELECT n + 1 FROM seq WHERE n < 99
    )
    SELECT a.n * 100 + b.n + 1 AS age_days
         , v_today - INTERVAL (a.n * 100 + b.n + 1) DAY AS business_date
      FROM seq a
     CROSS JOIN seq b
     WHERE a.n * 100 + b.n < v_years;

    INSERT INTO store_usage_day (store_id, business_date, closed_at, created_at, updated_at)
    SELECT 880000 + s.store_no, d.business_date
         , d.business_date + INTERVAL 12 HOUR
         , d.business_date + INTERVAL 12 HOUR
         , d.business_date + INTERVAL 12 HOUR
      FROM sf88_store s
      JOIN sf88_day d ON d.age_days <= s.history_days;

    -- 공급분 전환 기간에는 같은 수요를 기존 5%와 신규 잔량으로 나눠 매장 총소모량을 유지한다.
    CREATE TEMPORARY TABLE sf88_usage AS
    WITH demand AS (
        SELECT i.item_id, i.store_id, i.code, i.price, i.new_days, d.age_days, d.business_date
             , ROUND(i.daily * (85 + MOD(d.age_days * 13 + i.base_item_id, 21)
                           + IF(WEEKDAY(d.business_date) >= 5, 20, 0)
                           + IF(MONTH(d.business_date) IN (6, 7, 8), 10, 0)) / 100) AS total_units
          FROM sf88_item i
          JOIN sf88_day d ON d.age_days <= i.age_days
    )
    SELECT item_id, store_id, code, price, age_days, business_date
         , (age_days - 1) DIV 7 * 2 + (MOD(age_days - 1, 7) >= 3) AS batch_no
         , CASE WHEN age_days > new_days THEN total_units
                WHEN code <= 8 THEN total_units DIV 20
                ELSE total_units - (total_units DIV 20) END AS units
      FROM demand;

    CREATE TEMPORARY TABLE sf88_supply AS
    SELECT store_id * 1000 + batch_no AS receipt_id
         , store_id, item_id, MIN(business_date) AS received_at, SUM(units) AS units
      FROM sf88_usage
     WHERE code <= 8
     GROUP BY store_id, item_id, batch_no;

    -- 신규 공급분은 당일 소모량만 입고한다. 최근 2·4·3일은 두 번 나눠 받아 총 9·10·10회로 맞춘다.
    INSERT INTO sf88_supply (receipt_id, store_id, item_id, received_at, units)
    WITH deliveries AS (
        SELECT store_id, item_id, age_days, business_date, units
             , age_days <= CASE code WHEN 9 THEN 2 WHEN 10 THEN 4 ELSE 3 END AS twice
          FROM sf88_usage
         WHERE code >= 9
    )
    SELECT d.store_id * 1000 + 400 + d.age_days * 2 + p.part, d.store_id, d.item_id
         , d.business_date
         , CASE WHEN NOT d.twice THEN d.units
                WHEN p.part = 0 THEN d.units DIV 2
                ELSE d.units - (d.units DIV 2) END
      FROM deliveries d
      JOIN (SELECT 0 AS part UNION ALL SELECT 1) p ON p.part = 0 OR d.twice;

    INSERT INTO purchase_order (id, store_id, supplier_id, ordered_on, created_at, updated_at)
    SELECT DISTINCT b.receipt_id, b.store_id, s.owner_id, b.received_at
         , b.received_at - INTERVAL 1 HOUR, b.received_at - INTERVAL 1 HOUR
      FROM sf88_supply b
      JOIN sf88_store s ON 880000 + s.store_no = b.store_id;

    INSERT INTO purchase_order_line (purchase_order_id, item_id, quantity, base_unit)
    SELECT b.receipt_id, b.item_id, b.units, i.unit
      FROM sf88_supply b
      JOIN sf88_item i ON i.item_id = b.item_id;

    INSERT INTO stock_receipt (id, store_id, received_at, actor_type, actor_owner_id)
    SELECT DISTINCT b.receipt_id, b.store_id
         , b.received_at + INTERVAL IF(MOD(b.receipt_id, 1000) > 400, 1 + MOD(b.receipt_id, 2), 0) HOUR
         , 'OWNER', s.owner_id
      FROM sf88_supply b
      JOIN sf88_store s ON 880000 + s.store_no = b.store_id;

    INSERT INTO stock_receipt_line (stock_receipt_id, item_id, quantity)
    SELECT receipt_id, item_id, units FROM sf88_supply;

    -- 먼저 모든 변동을 시간순으로 구성한다. 1번 원두와 4번 컵은 각각 부족·과잉 사례다.
    CREATE TEMPORARY TABLE sf88_event (
        item_id          BIGINT      NOT NULL
      , business_date    DATE        NOT NULL
      , occurred_at      DATETIME    NOT NULL
      , movement_type    VARCHAR(32) NOT NULL
      , delta            BIGINT      NOT NULL
      , receipt_line_id  BIGINT      NULL
      , sale_price       BIGINT      NULL
    );
    INSERT INTO sf88_event (item_id, business_date, occurred_at, movement_type, delta)
    SELECT item_id, v_today - INTERVAL age_days DAY
         , v_today - INTERVAL age_days DAY - INTERVAL 9 HOUR
         , 'INITIAL_STOCK', daily * CASE WHEN code = 1 THEN 1 WHEN code = 4 THEN 16
                                         WHEN code >= 9 THEN 2 ELSE 5 END
      FROM sf88_item;

    INSERT INTO sf88_event (item_id, business_date, occurred_at, movement_type, delta, receipt_line_id)
    SELECT b.item_id, b.received_at, r.received_at, 'RECEIPT', b.units, l.id
      FROM sf88_supply b
      JOIN stock_receipt r ON r.id = b.receipt_id
      JOIN stock_receipt_line l ON l.stock_receipt_id = r.id AND l.item_id = b.item_id;

    INSERT INTO sf88_event (item_id, business_date, occurred_at, movement_type, delta, sale_price)
    SELECT item_id, business_date, business_date + INTERVAL 8 HOUR
         , IF(price IS NULL, 'CONSUMPTION_ISSUE', 'SALE'), -units, price
      FROM sf88_usage;

    INSERT INTO sf88_event (item_id, business_date, occurred_at, movement_type, delta)
    SELECT item_id, business_date, business_date + INTERVAL 11 HOUR
         , 'STOCKTAKE_ADJUSTMENT', IF(MOD(age_days, 14) = 1, -1, 1)
      FROM sf88_usage
     WHERE MOD(age_days, 7) = 1;

    CREATE TEMPORARY TABLE sf88_ledger AS
    SELECT e.*
         , ROW_NUMBER() OVER w AS version_no
         , SUM(e.delta) OVER w AS remaining
         , COUNT(*) OVER (PARTITION BY e.item_id) AS last_version
      FROM sf88_event e
    WINDOW w AS (PARTITION BY e.item_id ORDER BY e.occurred_at);

    INSERT INTO stock_balance (id, store_id, item_id, quantity, version, created_at, updated_at)
    SELECT l.item_id, i.store_id, l.item_id, l.remaining, l.version_no, i.created_at, l.occurred_at
      FROM sf88_ledger l
      JOIN item i ON i.id = l.item_id
     WHERE l.version_no = l.last_version;

    INSERT INTO stocktake (
        stock_balance_id, counted_quantity, expected_version, counted_at, actor_type, actor_owner_id
    )
    SELECT l.item_id, l.remaining, l.version_no - 1, l.occurred_at, 'OWNER', i.owner_id
      FROM sf88_ledger l
      JOIN sf88_item i ON i.item_id = l.item_id
     WHERE l.movement_type = 'STOCKTAKE_ADJUSTMENT';

    INSERT INTO stock_movement (
        stock_balance_id, balance_version, movement_type, quantity_before, quantity_delta
      , quantity_after, business_date, occurred_at, actor_type, actor_owner_id
      , receipt_line_id, stocktake_id, sale_unit_price_snapshot, sales_amount_delta
    )
    SELECT l.item_id, l.version_no, l.movement_type, l.remaining - l.delta, l.delta
         , l.remaining, l.business_date, l.occurred_at, 'OWNER', i.owner_id
         , l.receipt_line_id, t.id, l.sale_price, -l.delta * l.sale_price
      FROM sf88_ledger l
      JOIN sf88_item i ON i.item_id = l.item_id
      LEFT JOIN stocktake t ON t.stock_balance_id = l.item_id AND t.expected_version = l.version_no - 1
     ORDER BY l.item_id, l.version_no;

    -- PortOne 전환 전의 공통 CHECK 제약에서는 신규 토스페이 코드가 허용되지 않는다.
    IF EXISTS (
        SELECT 1
          FROM information_schema.table_constraints
         WHERE constraint_schema = DATABASE()
           AND table_name = 'payment'
           AND constraint_name = 'chk_payment_provider_code_code'
    ) THEN
        SET v_second_provider = 'KAKAOPAY';
    END IF;

    -- 30일 단위 이용권. 마지막 가상 결제는 환불 가능 시간(24시간)을 지난 상태다.
    INSERT INTO payment (
        owner_id, provider_code, request_key, merchant_order_id, provider_payment_id
      , amount, status, requested_at, approved_at
    )
    SELECT h.owner_id, IF(MOD(d.age_days, 2) = 1, 'KAKAOPAY', v_second_provider)
         , CONCAT('sf88-v1-request-', h.owner_id, '-', d.age_days - 1)
         , CONCAT('sf88-v1-plan-', h.owner_id, '-', d.age_days - 1)
         , CONCAT('sf88-v1-approved-', h.owner_id, '-', d.age_days - 1)
         , 9900, 'APPROVED'
         , v_today - INTERVAL (3 + (d.age_days - 1) * 30) DAY - INTERVAL 1 MINUTE
         , v_today - INTERVAL (3 + (d.age_days - 1) * 30) DAY
      FROM (SELECT owner_id, MAX(history_days) AS days_open FROM sf88_store GROUP BY owner_id) h
      JOIN sf88_day d ON d.age_days <= 1 + CEIL(h.days_open / 30);

    INSERT INTO payment (
        owner_id, provider_code, request_key, merchant_order_id, provider_payment_id
      , amount, status, requested_at, approved_at
    )
    VALUES (880007, 'KAKAOPAY', 'sf88-v1-return', 'sf88-v1-return', 'sf88-v1-return'
          , 9900, 'APPROVED', v_today - INTERVAL 1120 DAY, v_today - INTERVAL 1120 DAY + INTERVAL 1 MINUTE);

    INSERT INTO entitlement (owner_id, payment_id, acquired_at, starts_at, expires_at)
    SELECT p.owner_id, p.id, p.approved_at, p.approved_at, p.approved_at + INTERVAL 30 DAY
      FROM payment p
      JOIN sf88_account a ON a.owner_id = p.owner_id;

    INSERT INTO refund (
        payment_id, request_key, portone_idempotency_key, provider_refund_id
      , amount, status, requested_at, resolved_at
    )
    SELECT p.id, 'sf88-refund', '88000000-0000-4000-8000-000000000001', 'sf88-refunded'
         , p.amount, 'SUCCEEDED', p.approved_at + INTERVAL 1 HOUR, p.approved_at + INTERVAL 61 MINUTE
      FROM payment p
     WHERE p.merchant_order_id = 'sf88-v1-return';

    -- 과거 헤더 알림만 추가한다. 발송 대기열에는 가상 이력을 넣지 않는다.
    INSERT INTO notification (owner_id, store_id, item_id, type_code, event_key, notified_at, header_visible)
    SELECT i.owner_id, i.store_id, i.item_id
         , IF(i.code = 1, 'STOCK_SHORTAGE', 'STOCK_EXCESS')
         , CONCAT('stock:', i.store_id, ':item:', i.item_id
                , IF(i.code = 1, ':STOCK_SHORTAGE:', ':STOCK_EXCESS:')
                , DATE(b.updated_at + INTERVAL 9 HOUR))
         , b.updated_at, TRUE
      FROM sf88_item i
      JOIN stock_balance b ON b.item_id = i.item_id
     WHERE i.code IN (1, 4);

    INSERT INTO notification (owner_id, type_code, event_key, notified_at, header_visible)
    SELECT e.owner_id, 'ENTITLEMENT_EXPIRY'
         , CONCAT('entitlement:expires:', DATE_FORMAT(e.expires_at, '%Y%m%dT%H%i%s%f'), ':days:7')
         , e.expires_at - INTERVAL 7 DAY, TRUE
      FROM entitlement e
      JOIN payment p ON p.id = e.payment_id
      JOIN sf88_account a ON a.owner_id = e.owner_id
     WHERE p.merchant_order_id = CONCAT('sf88-v1-plan-', e.owner_id, '-1');

    DROP TEMPORARY TABLE sf88_account, sf88_store, sf88_item, sf88_day, sf88_usage
                       , sf88_supply, sf88_event, sf88_ledger;
    COMMIT;
END$$
DELIMITER ;

SET @sf88_call = IF(@sf88_allowed, 'CALL stockflow_seed_demo_88()', 'DO 0');
PREPARE sf88_call FROM @sf88_call;
EXECUTE sf88_call;
DEALLOCATE PREPARE sf88_call;
DROP PROCEDURE stockflow_seed_demo_88;
SET SESSION transaction_read_only = @sf88_read_only;
