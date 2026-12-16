# #88 시연 서버 준비와 최초 적재

[공통 수동 테스트](../qa/README.md#환경과-증빙) 전에는 기존 데이터를 유지한다. **배포만으로는 `data.sql`이 실행되지 않는다.** 최종 시연 전에는 [초기화와 재적재](aws-demo-operations.md#시연-db-초기화)를 따른다.

## 01. 시연 DB 확인

1. 팀에 접속 중지를 공지하고 진행 중인 배포·DB 작업이 끝났는지 확인한다. [시연 RDS](aws-demo-operations.md#적용-환경)와 백업·복구 지점을 확인한다.
2. 인프라 담당자가 `stockflow`를 선택해 [조회 SQL](#seed-check) 세 결과를 기록한다. MySQL 8.4, `db_read_only=0`, `seed_routines=0`을 확인한다. 연결 대상이나 조회 권한이 불분명하면 중단한다.
3. 최초 적재 전에는 전체 점주·매장 수 외에 두 번째와 세 번째 결과가 모두 0이어야 한다. `markers=7`이면 기존 적재를 확인한다. 일부 표식이나 식별자 충돌이 있으면 기존 행을 삭제하지 않고 원인을 확인한다.

## 02. 기존 DB 변경

이전 배포와 대상 커밋 사이의 DB 변경을 확인한다. 이번 배포는 [인수인계 게시판 적용 순서](db-schema-operations.md#handover-board)를 따른다. 적용 후 같은 조회로 테이블 2개·활성 CHECK 3개와 기존 건수 유지를 확인한다. 두 테이블과 제약이 이미 일치하면 SQL 적용을 건너뛴다.

<a id="server-mappings"></a>

## 03. A·B 상권 매핑 준비

양쪽 서버의 Session Manager 셸에서 각각 [설정 명령](#prepare-mappings)을 실행한다. [상권 매핑 73건](https://github.com/heebaek200/stockflow/blob/98e9564e973cdc74898c60fab6e81e9147c5b73a/scripts/demo-data/area-mappings.yaml)의 버전과 SHA-256은 이번 배포 기준이다.

- 각 서버의 `compose.yaml`을 `compose.before-sf88.*`로 백업하고 `backend`에 읽기 전용 마운트와 `SPRING_CONFIG_IMPORT`를 추가한다. 같은 설정이면 유지한다. 배포 시 이미지만 지정하는 override를 사용하므로 `compose.override.yaml`에만 매핑이 있으면 중단한다.
- A와 B 모두 `READY`가 표시돼야 한다. 이때 기존 컨테이너는 그대로 실행 중이다. `STOP` 또는 출력 누락 시 기존 import·마운트와 파일 차이를 확인한다. 수동으로 컨테이너를 교체하지 않는다.

## 04. 순차 배포와 적용 확인

[수동 배포](issue-84-aws-demo-cicd.md#deploy-and-recover)에서 `main`의 CI 통과 커밋과 `deploy`를 지정한다. B에 이어 A가 ALB에 정상 복귀하고 공개 HTTPS 검사를 통과해야 한다.

실패·취소 시 적재를 보류하고 [ALB 순차 배포 중단과 복구 기준](issue-86-alb-rolling-deployment.md#alb-recovery)에 따라 SSM 실행 상태와 대상 등록을 확인한다. 이미지 복원이 필요할 때만 [해당 실행의 백업](issue-84-aws-demo-cicd.md#manual-recovery)을 사용한다. A·B 모두 ALB 대상 그룹에 8080 포트로 등록돼 `healthy`이고 백엔드 이미지 다이제스트가 일치하며 공개 HTTPS 검사를 통과해야 복구 완료다.

배포 성공 후 양쪽 셸에서 아래 명령을 실행한다. `A APPLIED`와 `B APPLIED` 중 하나라도 출력되지 않으면 적재를 보류하고 해당 컨테이너의 마운트·설정 경로·파일 해시를 확인한다.

```bash
sudo sh -eu <<'SF88_VERIFY'
# 실행 중인 backend만 검사한다. 환경 변수 목록과 Compose 전체 설정은 출력하지 않는다.
if [ -f /home/ubuntu/stockflow-demo/compose.yaml ] && [ ! -f /etc/stockflow/backend-b/compose.yaml ]; then
    role=A
    cd /home/ubuntu/stockflow-demo
elif [ -f /etc/stockflow/backend-b/compose.yaml ] && [ ! -f /home/ubuntu/stockflow-demo/compose.yaml ]; then
    role=B
    cd /etc/stockflow/backend-b
else
    exit 1
fi
id=$(docker compose ps -q backend)
test -n "$id"
mount=$(docker inspect --format '{{range .Mounts}}{{if eq .Destination "/app/area-mappings.yaml"}}{{.Type}}:{{.RW}}{{end}}{{end}}' "$id")
test "$mount" = 'bind:false'
docker exec "$id" sh -ec 'test "$SPRING_CONFIG_IMPORT" = "file:/app/area-mappings.yaml" && test -r /app/area-mappings.yaml'
sum=$(docker exec "$id" sha256sum /app/area-mappings.yaml)
test "$sum" = '538cf1ef5452678a705279fb96a33f24001e01c209508b923dddd16000a31f39  /app/area-mappings.yaml'
echo "$role APPLIED mappings=73 mount=ro"
SF88_VERIFY
```

## 05. 공통 테스트 전에 한 번 적재

최초 적재일(한국 시간)이 추천 이력과 이용권의 기준일이다. 인프라 담당자는 [적재 권한과 계정 파일](../qa/README.md#초기-데이터-적재)을 확인한다. [조원용 MySQL 계정](issue-130-demo-db-access-setup.md)은 프로시저 생성 권한이 없다.

시연 DB 전용 연결에서 [조회 SQL](#seed-check)을 다시 실행한다. 02 직후와 일치하면 아래 세션 변수를 설정한다. 서버 A·B가 같은 RDS를 사용하므로 적재는 한 번만 실행한다.

```sql
SET @sf88_environment = 'demo';
SET @sf88_database = 'stockflow';
```

**같은 연결**에서 기존 `~/.stockflow/demo88/accounts.sql`을 실행한 뒤 아래 값이 `stockflow demo stockflow 7`인지 확인한다. 값이 다르거나 `NULL`이면 적재하지 않는다.

```sql
SELECT DATABASE() AS db_name
     , @sf88_environment AS target_env
     , @sf88_database AS target_db
     , JSON_LENGTH(@sf88_accounts) AS account_sets;
```

세션을 확인한 연결에서 배포 커밋의 `src/main/resources/db/data.sql` 전체를 한 번 실행한다. Workbench에서는 위 조회를 실행한 탭에 파일 내용을 붙여 넣고 해당 SQL 전체를 선택해 실행한다. 재연결됐다면 세션 변수 설정과 계정 입력부터 다시 확인한다. 오류가 나면 재실행하지 말고 [조회 SQL](#seed-check)로 상태를 확인한다. 계정 파일과 `logins.tsv`는 저장소나 증빙에 포함하지 않는다.

## 06. 적재 결과와 업무 동작 확인

### 06-1. DB 검증

[조회 SQL](#seed-check)로 `seed_routines=0`과 아래 값을 확인한다. 기존 데이터가 바뀌었거나 건수가 다르면 추가 실행을 보류한다.

| 조회 항목 | 최초 적재 직후 기대값 |
|---|---|
| 전체 점주·매장 | 적재 직전 대비 +7명·+13곳 |
| 표식·점주·매장·점원·품목·상권 자료 | `7 7 13 14 125 12` |
| 유효 이용권 보유 점주·현재고·원장 불일치·발송 대기 | `7 125 0 0` |

### 06-2. 로그인과 권한 표시

[인프라 담당자](issue-130-password-delivery.md)의 [배정 계정](../qa/README.md#초기-데이터-적재)으로 확인한다. 계정을 바꿀 때는 **내 계정 → 로그아웃**을 사용한다. 권한과 입고 수량은 변경하지 않는다.

| 로그인 | 확인할 화면 |
|---|---|
| 점주 | 두 점포의 대시보드를 전환한다. **내 계정**의 이용권은 사용 중이고 **점원 관리**에서 본점 점원 2명은 각자 담당 권한만 선택돼 있다. |
| 대시보드 담당 점원 | 본점 대시보드가 열린다. **점원 업무 → 실입고 입력 → 실입고 이력 → 상세 보기**에서 수량 정정이 보이지 않는다. |
| 입고 정정 담당 점원 | 점원 업무가 열리고 대시보드 메뉴가 없다. 같은 미취소 입고 상세에 수량 정정이 표시된다. |

### 06-3. 추천 출처 확인

적재 당일 5번 점주로 [발주 추천 API](../api-design.md#post-api-stores-storeid-recommendations)를 각 행마다 한 번 호출한다. `expectedReceiptOn`은 한국 시간 기준 당일로 지정한다. HTTP 상태와 `data.sourceType`을 확인한다.

| 점포 (`storeId`) | 품목 (`itemId`) | HTTP | 출처 |
|---|---|---:|---|
| 모래 공방점 (`880012`) | 에스프레소 원두 (`881201`) | 201 | `AREA_REFERENCE` |
| 모래 본점 (`880013`) | 에스프레소 원두 (`881301`) | 201 | `STORE_HISTORY` |
| 모래 공방점 (`880012`) | 말차 파우더 (`881205`) | 200 | `NONE` |

원두는 추천 이력이 한 건씩 저장된다. 말차는 응답에서 `200 NONE`과 `id`·`recommendedQuantity`가 모두 `null`인지 확인한다. 말차 이력 0건만으로는 요청 성공을 판정할 수 없다. 응답이 끊기면 [저장 이력](#business-check)을 조회하고 이미 저장된 원두 추천은 다시 요청하지 않는다.

### 06-4. 업무 이력 확인

시연 DB에서 [추천·알림·결제 이력 조회](#business-check)를 실행한다. 첫 결과는 `1 1 0 2`, 두 번째는 `13 13 6 54 47 1`이다. [가상 결제·환불 사례](../database-design.md#초기-데이터-검증-기준)는 이력만 조회한다.

<a id="handoff"></a>

## 07. 수동 테스트 이슈 배정과 계정 전달

수동 테스트 이슈를 배정할 때 조원 4명에게 각자의 QA 번호에 맞는 점주·점원 로그인 정보를 [Bitwarden Send로 개별 전달](issue-130-password-delivery.md)한다. [시연 주소](aws-demo-operations.md#적용-환경)와 [공통 테스트 수칙](../qa/README.md#환경과-증빙)을 안내하고 각자 배정된 두 매장과 [Workbench 접속](issue-130-demo-db-access-setup.md)을 확인한다.

계정 전달 시 데이터를 다시 적재하지 않는다. [추천 출처 전환 시나리오](../qa/recommendation.md#추천-출처-전환)의 D는 시연 DB 최초 적재일이다.

<a id="demo-record"></a>

## 2026-12-16 시연 환경 기록 (KST)

| 단계 | 확인 결과 |
|---|---|
| 01 | `stockflow` · MySQL `8.4.11` · 쓰기 가능. 점주 8명·매장 1곳. 적재 표식과 대상 ID 사용 건수 0 |
| 02 | 인수인계 테이블 0 → 2개, 활성 CHECK 0 → 3개. 점주·매장 수 유지, 적재 프로시저 0개. 적재 전 두 번째·세 번째 결과는 `8 1 0 0 0 0 0 0`, `0 0 0 0` |
| 03 | A·B 모두 `READY` |
| 04 배포 | [Foundation CI](https://github.com/heebaek200/stockflow/actions/runs/49727194490) 통과 · [Demo deployment #14](https://github.com/heebaek200/stockflow/actions/runs/49734309501) 성공 · `deploy` · `98e9564e973cdc74898c60fab6e81e9147c5b73a` |
| 04 검증 | [배포 로그](https://github.com/heebaek200/stockflow/actions/runs/49734309501/job/153208522031)에서 B 15:31:21, A 15:37:45에 ALB `healthy` 확인. 공개 `/login`·JS·CSS 200, 미인증 `/api/auth/me` 401 |
| 04 매핑 | 실행 중인 A·B 모두 `APPLIED mappings=73 mount=ro` 확인. 상권 매핑 파일의 SHA-256과 설정 경로 일치 |
| 05 준비 | 적재 직전 세 조회 결과가 02 직후와 일치. 같은 연결에서 `stockflow demo stockflow 7` 확인 |
| 05 적재 | 최초 적재 완료. 전체 점주 8 → 15명, 매장 1 → 14곳 |
| 06-1 | `stockflow 8.4.11 0 2 3 0` · `15 14 7 7 13 14 125 12` · `7 125 0 0`. [조회 SQL](#seed-check) 3번으로 다시 확인한 결과, 현재고 125건 모두 마지막 재고 변동의 수량·버전과 일치했다. |
| 06-2 | 5번 점주와 본점 점원 2명 로그인 확인. 두 점포 전환, 이용권 사용 중, 점원별 대시보드·수량 정정 표시 확인 |
| 06-3 | 배포 #14에서 추천 화면은 미연결. API 3건 모두 통과, 로그아웃 204. 공방점 원두 `201 AREA_REFERENCE`, 본점 원두 `201 STORE_HISTORY`, 공방점 말차 `200 NONE`. 저장 이력 `1 1 0 2` 확인 |
| 06-4 | `13 13 6 54 47 1` 확인. 재고 부족·과잉 알림 각 13개 점포, 만료 알림 6명, 가상 이용권 결제 54건, 만료 이용권 47건, 별도 전액 환불 1건 |

<a id="business-check"></a>

## 추천·알림·결제 이력 조회

```sql
-- 같은 날 5번 점주로 추천 세 건을 한 번씩 요청한 직후 확인한다.
-- 순서대로 공방점 원두, 본점 원두, 공방점 말차의 저장 건수다.
SELECT COUNT(CASE WHEN item_id = 881201 AND source_type = 'AREA_REFERENCE' THEN 1 END) AS area_bean
     , COUNT(CASE WHEN item_id = 881301 AND source_type = 'STORE_HISTORY' THEN 1 END) AS history_bean
     , COUNT(CASE WHEN item_id = 881205 THEN 1 END) AS matcha
     , COUNT(*) AS total_snapshots
  FROM recommendation_snapshot
 WHERE item_id IN (881201, 881301, 881205)
   AND expected_receipt_on = DATE(UTC_TIMESTAMP() + INTERVAL 9 HOUR);

-- 재고 알림은 점포 수, 만료 알림은 점주 수로 집계한다.
-- 이용권 결제와 만료 건수에서 별도의 가상 환불 사례는 제외한다.
SELECT COUNT(DISTINCT CASE WHEN type_code = 'STOCK_SHORTAGE' THEN store_id END) AS shortage_stores
     , COUNT(DISTINCT CASE WHEN type_code = 'STOCK_EXCESS' THEN store_id END) AS excess_stores
     , COUNT(DISTINCT CASE WHEN type_code = 'ENTITLEMENT_EXPIRY' THEN owner_id END) AS expiry_owners
     , (SELECT COUNT(*)
          FROM payment
         WHERE owner_id BETWEEN 880001 AND 880007
           AND merchant_order_id LIKE 'sf88-v1-plan-%'
           AND status = 'APPROVED') AS plan_payments
     , (SELECT COUNT(*)
          FROM entitlement e
          JOIN payment p ON p.id = e.payment_id AND p.owner_id = e.owner_id
         WHERE e.owner_id BETWEEN 880001 AND 880007
           AND p.merchant_order_id LIKE 'sf88-v1-plan-%'
           AND e.expires_at <= UTC_TIMESTAMP()) AS expired_plans
     , (SELECT COUNT(*)
          FROM refund r
          JOIN payment p ON p.id = r.payment_id
         WHERE p.owner_id = 880007
           AND p.merchant_order_id = 'sf88-v1-return'
           AND r.status = 'SUCCEEDED'
           AND r.amount = p.amount) AS full_refunds
  FROM notification
 WHERE owner_id BETWEEN 880001 AND 880007;
```

<a id="seed-check"></a>

## 적재 전후 조회 SQL

```sql
-- StockFlow #88 | 시연 DB 적재 전후 확인 (MySQL 8.4, SELECT 전용)
-- Workbench에서 시연 RDS database-stockflow에 연결하고 기본 스키마 stockflow를 선택한 뒤 실행한다.
-- DB 이름만으로 시연·운영 환경을 구분할 수 없으므로 연결 대상을 먼저 확인한다.
-- 이 파일은 테이블 생성, 데이터 적재, 삭제, 세션 설정을 실행하지 않는다.

-- 1. 최근 배포 이후 추가된 인수인계 테이블과 활성 CHECK 수를 확인한다.
-- 2개·3개면 정의를 원본 SQL과 대조한다. 일부만 존재하거나 조회 권한이 불명확하면 적용을 보류한다.
SELECT DATABASE() AS db_name
     , VERSION() AS mysql_version
     , @@GLOBAL.read_only AS db_read_only
     , (SELECT COUNT(*)
          FROM information_schema.tables
         WHERE table_schema = DATABASE()
           AND table_type = 'BASE TABLE'
           AND table_name IN ('handover_post', 'handover_post_comment')) AS handover_tables
     , (SELECT COUNT(*)
          FROM information_schema.table_constraints
         WHERE table_schema = DATABASE()
           AND constraint_type = 'CHECK'
           AND enforced = 'YES'
           AND ((table_name = 'handover_post'
                 AND constraint_name IN ('ck_handover_post_author', 'ck_handover_post_category'))
             OR (table_name = 'handover_post_comment'
                 AND constraint_name = 'ck_handover_comment_author'))) AS handover_checks
     , (SELECT COUNT(*)
          FROM information_schema.routines
         WHERE routine_schema = DATABASE()
           AND routine_type = 'PROCEDURE'
           AND routine_name = 'stockflow_seed_demo_88') AS seed_routines;

-- 2. 첫 적재 전 전체 건수를 기록한다. 첫 적재 후 기존 점주·매장에 7명·13곳이 더해진다.
-- 초기화 직후 빈 DB에 다시 적재하면 전체 점주 7명·매장 13곳이다.
-- 최초 적재 전에는 markers가 0, 정상 적재 후에는 7이다. 일부만 있으면 작업을 중단한다.
SELECT (SELECT COUNT(*) FROM owner) AS total_owners
     , (SELECT COUNT(*) FROM store) AS total_stores
     , (SELECT COUNT(*)
          FROM payment p
          JOIN entitlement e ON e.payment_id = p.id AND e.owner_id = p.owner_id
         WHERE p.owner_id BETWEEN 880001 AND 880007
           AND p.merchant_order_id = CONCAT('sf88-v1-plan-', p.owner_id, '-0')
           AND p.request_key = CONCAT('sf88-v1-request-', p.owner_id, '-0')
           AND p.provider_payment_id = CONCAT('sf88-v1-approved-', p.owner_id, '-0')) AS markers
     , (SELECT COUNT(*) FROM owner WHERE id BETWEEN 880001 AND 880007) AS owner_ids
     , (SELECT COUNT(*) FROM store WHERE id BETWEEN 880001 AND 880013) AS store_ids
     , (SELECT COUNT(*) FROM staff WHERE owner_id BETWEEN 880001 AND 880007) AS staff_rows
     , (SELECT COUNT(*) FROM item WHERE store_id BETWEEN 880001 AND 880013) AS item_rows
     , (SELECT COUNT(*)
          FROM area_usage_reference
         WHERE id IN (880011, 880012, 880013, 880014, 880021, 880022, 880023, 880024, 880031, 880032, 880033, 880034)) AS area_ids;

-- 3. 첫 적재 직후 각각 7, 125, 0, 0을 기대한다. 수동 테스트로 바뀐 값은 별도로 대조한다.
-- 품목별 마지막 재고 변동이 없거나 그 버전 또는 수량이 현재고와 다르면 불일치로 집계한다.
SELECT (SELECT COUNT(DISTINCT e.owner_id)
          FROM entitlement e
         WHERE e.owner_id BETWEEN 880001 AND 880007
           AND e.starts_at <= UTC_TIMESTAMP()
           AND e.expires_at > UTC_TIMESTAMP()
           AND NOT EXISTS (
               SELECT 1
                 FROM refund r
                WHERE r.payment_id = e.payment_id
                  AND r.status = 'SUCCEEDED'
           )) AS active_owners
     , (SELECT COUNT(*) FROM stock_balance WHERE store_id BETWEEN 880001 AND 880013) AS balance_rows
     , (SELECT COUNT(*)
          FROM stock_balance b
          LEFT JOIN stock_movement m
            ON m.stock_balance_id = b.id
           AND m.balance_version = (
               SELECT MAX(h.balance_version)
                 FROM stock_movement h
                WHERE h.stock_balance_id = b.id
           )
         WHERE b.store_id BETWEEN 880001 AND 880013
           AND (m.id IS NULL OR m.balance_version <> b.version OR m.quantity_after <> b.quantity)) AS ledger_mismatches
     , (SELECT COUNT(*)
          FROM email_delivery d
          JOIN notification n ON n.id = d.notification_id
         WHERE n.owner_id BETWEEN 880001 AND 880007
           AND d.status = 'PENDING') AS pending_emails;
```

<a id="prepare-mappings"></a>

## A·B 상권 매핑 설정 명령

```bash
sudo flock -n /var/lock/stockflow-demo-deploy.lock python3 - <<'SF88' || echo 'STOP - check the message above and whether a deployment is running.'
"""Prepare the two demo servers one at a time. Do not restart any service."""
import hashlib, json, os, re, stat, subprocess, tempfile
from pathlib import Path

def require(ok, reason):
    """Stop without printing the Compose environment."""
    if not ok:
        raise SystemExit('STOP: ' + reason)

roots = {'A': Path('/home/ubuntu/stockflow-demo'), 'B': Path('/etc/stockflow/backend-b')}
roles = [r for r in roots if (roots[r] / 'compose.yaml').is_file()]
require(len(roles) == 1, 'check demo Compose directory')
role = roles[0]
os.chdir(roots[role])
os.umask(0o077)
base = Path('compose.yaml')
mapping = Path('area-mappings.yaml')
target = '/app/area-mappings.yaml'
location = 'file:' + target
digest = '538cf1ef5452678a705279fb96a33f24001e01c209508b923dddd16000a31f39'
url = 'https://raw.githubusercontent.com/heebaek200/stockflow/98e9564e973cdc74898c60fab6e81e9147c5b73a/scripts/demo-data/area-mappings.yaml'
require(not base.is_symlink() and not mapping.is_symlink(), 'unexpected symlink')
override = Path('compose.override.yaml')
require(role != 'B' or override.is_file(), 'B image override missing')

def model(path, *, release_image=None):
    """Resolve the current override or the image-only override used during deployment."""
    cmd = ['docker', 'compose', '-f', str(path)]
    data = None
    if release_image is not None:
        cmd += ['-f', '-']
        data = json.dumps({'services': {'backend': {'image': release_image}}}).encode()
    elif override.is_file():
        cmd += ['-f', str(override)]
    proc = subprocess.run(cmd + ['config', '--format', 'json'], input=data, capture_output=True)
    require(proc.returncode == 0, 'Compose validation failed')
    return json.loads(proc.stdout)

def has_mapping(service):
    """Require the mounted file to be read-only and match the import path."""
    mounts = [v for v in service.get('volumes', []) if v['target'] == target]
    return (len(mounts) == 1 and mounts[0].get('read_only') is True
            and mounts[0]['type'] == 'bind' and Path(mounts[0]['source']).resolve() == mapping.resolve()
            and service.get('environment', {}).get('SPRING_CONFIG_IMPORT') == location)

def verify_release(path, service):
    """Check that the mapping survives the image-only override used by both deploy scripts."""
    deployed = model(path, release_image=service['image'])['services']['backend']
    require(deployed.get('environment', {}).get('SPRING_PROFILES_ACTIVE') == 'demo',
            'deployment would lose demo profile')
    require(has_mapping(deployed), 'deployment would lose mapping; check compose.yaml')

old = base.read_bytes()
before = model(base)
backend = before['services']['backend']
env = backend['environment']
require(env.get('SPRING_PROFILES_ACTIVE') == 'demo', 'unexpected Spring profile')
if mapping.exists():
    require(mapping.is_file() and hashlib.sha256(mapping.read_bytes()).hexdigest() == digest,
            'existing mapping differs; no overwrite')
    require(mapping.stat().st_mode & 4, 'existing mapping not readable by app')
if has_mapping(backend) and mapping.exists():
    verify_release(base, backend)
    print(role, 'READY existing mappings=73 mount=ro restart=no')
    raise SystemExit(0)
require('SPRING_CONFIG_IMPORT' not in env and 'area-mappings.yaml' not in old.decode(),
        'existing import or volume; review before combining')
require(not any(v['target'] == target for v in backend.get('volumes', [])), 'target in use')

# Only edit the backend section. Keep Redis, TLS, port bindings and image overrides.
text = old.decode()
match = re.search(r'(?ms)^  backend:\n.*?(?=^  [^ \n]|^[^ \n]|\Z)', text)
require(match, 'backend section differs')
block = match.group()
profile = '      SPRING_PROFILES_ACTIVE: demo\n'
volumes = '    volumes:\n'
require(block.count(profile) == 1 and block.count(volumes) == 1, 'Compose layout differs')
edited = block.replace(profile, profile + '      SPRING_CONFIG_IMPORT: ' + location + '\n')
edited = edited.replace(volumes, volumes + '''      - type: bind
        source: ./area-mappings.yaml
        target: /app/area-mappings.yaml
        read_only: true
        bind:
          create_host_path: false
''')
new = text[:match.start()] + edited + text[match.end():]
download = not mapping.exists()
if download:
    data = subprocess.check_output(['curl', '-qfsS', '--max-time', '25', url])
    require(hashlib.sha256(data).hexdigest() == digest and data.count(b'store-id:') == 73,
            'mapping verification failed')

with tempfile.NamedTemporaryFile(dir='.', prefix='compose.sf88.', suffix='.yaml', delete=False) as f:
    candidate = Path(f.name)
    f.write(new.encode())
try:
    verified = model(candidate)
    svc = verified['services']['backend']
    require(has_mapping(svc), 'missing import or read-only mount')
    verify_release(candidate, svc)
    del svc['environment']['SPRING_CONFIG_IMPORT']
    svc['volumes'] = [v for v in svc['volumes'] if v['target'] != target]
    require(verified == before, 'unrelated settings changed')
    require(base.read_bytes() == old, 'Compose changed during check')
    meta = base.stat()
    with tempfile.NamedTemporaryFile(dir='.', prefix='compose.before-sf88.', delete=False) as backup:
        backup.write(old)
    print(role, 'backup=' + Path(backup.name).name)
    if download:
        with mapping.open('xb') as m:
            m.write(data)
        mapping.chmod(0o444)
    require(hashlib.sha256(mapping.read_bytes()).hexdigest() == digest, 'verify mapping file')
    os.chown(candidate, meta.st_uid, meta.st_gid)
    candidate.chmod(stat.S_IMODE(meta.st_mode))
    candidate.replace(base)
finally:
    candidate.unlink(missing_ok=True)
print(role, 'READY mappings=73 mount=ro restart=no')
SF88
```
