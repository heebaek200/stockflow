# #114 시연 환경 테스트 결제와 환불

[이슈 #114](https://github.com/heebaek200/stockflow/issues/114) · [시연 주소와 인증 검증](issue-89-demo-email-social-login.md) · [결제·환불 API 계약](../api-design.md#테스트-결제와-환불)

DuckDNS 시연 주소에서 PortOne V2의 카카오페이와 토스페이 테스트 채널을 사용한다. 이슈 제목에는 토스페이먼츠가 적혀 있으며, 현재 계약과 구현의 결제 수단은 토스페이 `TOSS_PAY`다. 두 채널에서 결제 승인과 이용권 부여, 결제 취소·실패 반환, 전액 환불과 이용권 상태·기간 원복을 확인한다. 실제 결제가 발생하지 않는 테스트 수단을 확인한 뒤 요청한다. [PortOne 채택 결정](../decision-log.md#2026-12-03-portone-v2-결제-연동-채택) · [결제 샌드박스](../technical-validation/payment-sandbox.md#테스트-설정)

## 01. 시연 DB의 PortOne 전환 상태 조회

[#83의 전환 기록](issue-83-aws-demo-first-deploy.md)에는 `expand`·`verify` 완료, `contract` 미실행으로 기록돼 있다. `verify`는 확장 상태도 통과할 수 있으므로 현재 시연 DB에서 정리 단계의 컬럼과 제약을 직접 확인한다. 결제 쓰기는 정리 완료와 새 앱 기동·스키마 재검증을 확인한 뒤 연다. [DB 전환 계약](db-schema-operations.md#portone-db-전환)

1. 시연 EC2에서 [#84의 TLS MySQL 접속 절차](issue-84-aws-demo-cicd.md#14-1-시연-db의-v004-적용-여부-조회)를 사용해 시연 RDS의 `stockflow` DB에 접속한다.
2. MySQL 프롬프트에서 아래 조회만 실행한다.

   ```sql
   SELECT DATABASE() AS active_database;

   SELECT table_name
        , column_name
        , is_nullable
     FROM information_schema.columns
    WHERE table_schema = DATABASE()
      AND ((table_name = 'payment' AND column_name = 'checkout_redirect_url')
        OR (table_name = 'refund' AND column_name = 'portone_idempotency_key'))
    ORDER BY table_name
           , column_name;

   SELECT constraint_name
        , constraint_type
     FROM information_schema.table_constraints
    WHERE constraint_schema = DATABASE()
      AND table_name = 'payment'
      AND constraint_name IN ('chk_payment_provider_code_code', 'fk_payment_provider_code')
    ORDER BY constraint_name;
   ```

| 관찰 항목 | 확장 상태 | 정리 후 기대 상태 |
| --- | --- | --- |
| `payment.checkout_redirect_url` | 있음 | 없음 |
| `refund.portone_idempotency_key` | `IS_NULLABLE = YES` | `IS_NULLABLE = NO` |
| `payment`의 결제사 제약 | `chk_payment_provider_code_code` | `fk_payment_provider_code` |

2026-12-10 시연 DB `stockflow`에서 `refund.portone_idempotency_key`의 `IS_NULLABLE = NO`를 확인했다. `payment.checkout_redirect_url`은 조회되지 않았다. `payment`의 결제사 제약은 기존 `chk_payment_provider_code_code`만 반환됐고 대체 외래 키 `fk_payment_provider_code`는 조회되지 않았다. [결제사 제약 조회 캡처](../qa/infrastructure/issue-114/step-01-portone-schema-state.png)

이 조합은 `contract`의 일부 변경이 반영된 상태다. 토스페이먼츠의 `TOSS_PAY`를 허용하는 최종 결제사 제약 전환은 아직 확인되지 않아 테스트 결제 쓰기를 보류한다.

## 02. PortOne 정리 재개 전 미확정 건 확인

같은 시연 DB에서 `contract`가 중단하는 조건을 건수로 확인한다. 거래 ID나 결제·환불 상세는 조회하지 않는다.

```sql
SELECT COUNT(*) AS pending_payments
  FROM payment
 WHERE status = 'PENDING';

SELECT COUNT(*) AS unresolved_refunds_without_key
  FROM refund
 WHERE portone_idempotency_key IS NULL
   AND status NOT IN ('FAILED', 'SUCCEEDED');
```

2026-12-10 작업자가 `pending_payments = 0`, `unresolved_refunds_without_key = 0`을 확인했다. 기존 버전 쓰기·복귀 기간 종료와 백업·복원 조건을 확인한 뒤 DB 정리를 재개한다. [DB 전환 계약](db-schema-operations.md#portone-db-전환)

## 03. 시연 RDS 수동 스냅샷 확보

1. 시연 이용자와 진행 중인 배포가 없는 시간에 시드니 리전 `ap-southeast-2`의 **RDS → 스냅샷 → 수동 → 스냅샷 생성**을 연다.
2. DB 인스턴스가 `database-stockflow`, 상태가 `Available`인지 확인한다. 스냅샷 이름은 `stockflow-before-portone-contract-20261210`을 사용하고, 같은 이름이 있으면 구분할 수 있는 접미사를 붙인다.
3. 생성한 수동 스냅샷의 상태가 `Available`이 될 때까지 기다린다. 이름과 상태를 기록한다. 캡처는 `docs/qa/infrastructure/issue-114/step-03-rds-snapshot-available.png`에 저장하고 계정 ID, ARN, 네트워크 식별자는 가린다. [RDS 수동 스냅샷 생성](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/USER_CreateSnapshot.html)

스냅샷 `stockflow-before-portone-contract-20261210`이 원본 `database-stockflow`에서 2026-12-10 11:49 KST에 생성됐으며 `Available` 및 진행 `완료`를 확인했다. 구버전 결제 쓰기·직접 복귀 기간 종료는 별도로 확인한다. [RDS 수동 스냅샷 증빙](../qa/infrastructure/issue-114/step-03-rds-snapshot-available.png)

## 04. 별도 RDS 인스턴스로 백업 복원 확인

1. 시드니 리전의 **RDS → 스냅샷 → 수동**에서 `stockflow-before-portone-contract-20261210`을 선택하고 **작업 → 스냅샷 복원**으로 이동한다.
2. 새 DB 인스턴스 식별자를 `stockflow-portone-restore-check`로 지정한다. 원본과 같은 VPC 및 DB 서브넷 그룹을 사용하고, **퍼블릭 액세스는 아니요**로 둔다. MySQL `3306`을 시연 EC2에만 허용하는 기존 RDS 보안 그룹을 지정한다. [RDS 스냅샷 복원 설정](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/USER_RestoreFromSnapshot.html)
3. 복원 대상이 **새 인스턴스**인지 확인하고 생성한다. `Available`이 되면 **복원본** 엔드포인트로 별도 TLS 연결을 열어 01절의 조회 세 개를 실행한다. EC2 `backend.env`는 기존 시연 DB 연결을 유지한다.
4. 복원본에서 `stockflow`, `refund.portone_idempotency_key = NO`, 기존 `chk_payment_provider_code_code`가 확인되면 복원 검증 결과를 기록한다. 원본 DB와 복원본 엔드포인트, ARN 및 계정 ID는 증빙에서 가린다.

복원본에 별도 RDS 비용이 발생할 수 있어 복원 검증을 보류했다. 작업자가 임시 복원본의 `Creating` 상태를 보고했다. 원본 DB와 스냅샷을 보존하고 임시 인스턴스만 정리한다. [Amazon RDS 요금](https://aws.amazon.com/rds/pricing/)

### 04-A. 임시 복원본 삭제

1. 시드니 리전 **RDS → 데이터베이스**에서 임시 복원본 `stockflow-portone-restore-check`만 선택하고 **작업 → 삭제**를 연다. `Creating` 상태에서 삭제 메뉴가 비활성화됐거나 AWS가 요청을 거부하면 상태를 새로고침하고 삭제가 가능한 시점에 다시 요청한다.
2. 임시 복원본의 **최종 스냅샷 생성** 및 **자동 백업 유지** 옵션은 해제한다. 원본 `database-stockflow`와 수동 스냅샷 `stockflow-before-portone-contract-20261210`은 보존한다. [RDS DB 인스턴스 삭제](https://docs.aws.amazon.com/AmazonRDS/latest/UserGuide/USER_DeleteInstance.html)
3. 2026-12-10 작업자가 임시 복원본이 RDS 데이터베이스 목록에서 사라졌음을 확인했다. 이 결과를 삭제 완료로 기록한다. 별도 RDS 복원 검증과 시연 DB `contract`는 보류한다.

## 05. PortOne V2 테스트 채널 생성 가능 여부 확인

PortOne 관리자 콘솔의 **결제 연동 → 연동 정보 → 채널 관리 → 채널 추가**를 연다. 환경을 **테스트**로 두고, PortOne V2에서 **카카오페이**와 **토스페이먼츠(신모듈)**를 각각 선택할 수 있는지 확인한다. 이미 테스트 채널이 있으면 목록에서 환경과 PG 이름을 확인한다. [PortOne 테스트 채널 설정](https://developers.portone.io/opi/ko/console/guide/channel-manage?v=v2) · [토스페이먼츠 V2](https://developers.portone.io/opi/ko/integration/pg/v2/tosspayments)

작업자가 테스트 환경의 채널 선택이 가능하다고 확인했다. 현재 결제 계약을 대조한 결과, 신규 연동에 선택할 항목은 카카오페이와 **토스페이**다. 05절의 토스페이먼츠(신모듈)는 최초 조회에 사용한 항목으로 기록한다. [PortOne 토스페이 V2](https://developers.portone.io/opi/ko/integration/pg/v2/tosspay-v2?v=v2)

## 06. 카카오페이·토스페이 테스트 채널 준비

1. 대표 상점의 **채널 관리**에서 시연용 카카오페이·토스페이 테스트 채널이 이미 있으면 재사용한다. 추가할 때는 환경 **테스트**, 채널 속성 **결제**, 결제 모듈은 **V2**를 지원하는 항목을 선택한다. 토스페이는 **간편결제 → 일반/정기결제 (V1·V2)** 모듈을 선택한다. 이 채널로 일회성 결제를 검증한다. [PortOne 채널 추가 안내](https://developers.portone.io/opi/ko/console/guide/channel-manage?v=v2) · [토스페이 V2 일반 결제](https://developers.portone.io/opi/ko/integration/pg/v2/tosspay-v2?v=v2)
2. 시연용 채널이 없다면 `StockFlow 카카오페이 테스트`, `StockFlow 토스페이 테스트`로 구분한다. 공용 테스트 MID 또는 이미 발급받은 테스트 MID를 사용할 수 있으면 저장한다. 새 계약이나 비용이 필요한 경우 저장 전 해당 안내를 확인한다.
3. 목록에서 두 채널의 환경이 **테스트**인지 확인한다. 증빙을 남기면 `docs/qa/infrastructure/issue-114/step-06-portone-test-channels.png`로 저장한다. PG 이름과 환경만 보이게 하고 상점 ID, 채널 키, MID 및 API Secret은 가린다.

작업자가 카카오페이와 토스페이 테스트 채널 준비를 완료했다. 결과는 텍스트로 보존한다.

## 07. PortOne V2 연결 값 준비

두 테스트 채널을 만든 상점에서 다음 값을 확인한다. 값은 승인된 비밀 저장소에 보관하고 증빙에는 키 이름과 준비 상태만 남긴다. [PortOne 채널 및 V2 API 키 안내](https://developers.portone.io/opi/ko/console/guide/channel-manage?v=v2)

| 서버 환경변수 | 콘솔의 출처 |
| --- | --- |
| `PORTONE_STORE_ID` | 연동 정보 → 식별코드 · API Keys → V2 API의 Store ID |
| `PORTONE_KAKAO_CHANNEL_KEY` | 카카오페이 테스트 채널의 채널 키 |
| `PORTONE_TOSS_CHANNEL_KEY` | 토스페이 테스트 채널의 채널 키 |
| `PORTONE_API_SECRET` | 같은 상점의 V2 API Secret |

시연 전용 V2 API Secret이 필요하면 Owner 또는 Admin이 발급한다. 발급 직후 한 번만 표시되므로 안전하게 저장할 수 있을 때 발급한다. 작업자가 네 값의 준비 완료를 확인했다. 서버 적용은 시연 DB 정리 및 재검증 이후에 진행한다.

## 08. 로컬 MySQL 8.4 검증 환경 준비

추가 RDS 인스턴스 대신 로컬 Docker Desktop에서 폐기 가능한 MySQL 8.4 DB를 사용한다. 저장소 스키마와 가상 데이터로 시연에서 관찰한 부분 적용 상태를 재현한 뒤 `contract`와 논리 백업 복원을 검증한다. 수동 RDS 스냅샷의 실제 복원 검증은 보류 상태로 남긴다. [MySQL 논리 백업 복원](https://dev.mysql.com/doc/refman/8.4/en/reloading-sql-format-dumps.html)

로컬 점검에서 Windows에 설치된 MySQL 클라이언트와 서버는 8.0 계열이었고 Docker CLI는 Linux 엔진에 연결되지 않았다. Docker Desktop을 실행한 뒤 로컬 PowerShell에서 아래 명령의 서버 버전이 출력되는지 확인한다.

```powershell
docker version --format '{{.Server.Version}}'
```

작업자가 Docker 서버 버전 `29.9.3`을 확인했다.

## 09. 로컬 MySQL 8.4 컨테이너 시작

로컬 PowerShell에서 아래 블록을 한 번에 실행한다. MySQL은 이 PC의 `127.0.0.1:13314`에서만 접근한다. 암호는 로컬 실습용으로 생성된다. 이후 검증에 같은 `$stockflowLabPassword`를 쓰므로 이 PowerShell 창을 유지한다. [MySQL 공식 이미지](https://hub.docker.com/_/mysql) · [Docker 루프백 포트 공개](https://docs.docker.com/engine/network/port-publishing/)

```powershell
$stockflowLabPassword = [guid]::NewGuid().ToString('N')
docker run --detach --rm --name stockflow-114-mysql `
  --publish 127.0.0.1:13314:3306 `
  --env MYSQL_DATABASE=stockflow_114_lab `
  --env MYSQL_USER=stockflow_114 `
  --env "MYSQL_PASSWORD=$stockflowLabPassword" `
  --env "MYSQL_ROOT_PASSWORD=$stockflowLabPassword" mysql:8.4
if ($LASTEXITCODE -ne 0) { throw '로컬 MySQL 컨테이너 생성 실패' }
```

초기화가 끝나면 같은 PowerShell에서 버전과 DB를 확인한다. 첫 요청에 연결 오류가 나면 잠시 기다린 뒤 이 조회만 다시 실행한다.

```powershell
docker exec --env "MYSQL_PWD=$stockflowLabPassword" stockflow-114-mysql `
  mysql --protocol=tcp --host=127.0.0.1 --user=stockflow_114 --database=stockflow_114_lab `
  --batch --skip-column-names --execute 'SELECT VERSION(), DATABASE();'
```

작업자가 `8.4.13  stockflow_114_lab`을 확인했다. 시연 RDS나 PortOne 자격 증명은 사용하지 않았다.

## 10. 로컬 DB에 시연의 부분 적용 상태 재현

현재 저장소의 `schema.sql`은 이미 `refund.portone_idempotency_key NOT NULL`을 만들고 `payment.checkout_redirect_url`을 정의하지 않는다. 여기에 원본 V001을 적용하면 01절에서 관찰한 기존 결제사 `CHECK`가 남는 조합을 재현할 수 있다. 따라서 V002를 다시 적용할 필요가 없다.

저장소 루트에서 09절과 같은 PowerShell 창으로 실행한다. `SOURCE` 대상은 로컬 컨테이너에 복사한 저장소 SQL이며, 비어 있는 `stockflow_114_lab`에만 적용한다.

```powershell
& {
  if (-not $stockflowLabPassword) { throw '09절에서 사용한 PowerShell 창에서 실행하세요.' }
  $mysqlArgs = @('exec', '--env', "MYSQL_PWD=$stockflowLabPassword", 'stockflow-114-mysql',
    'mysql', '--protocol=tcp', '--host=127.0.0.1', '--user=stockflow_114',
    '--database=stockflow_114_lab', '--batch', '--skip-column-names')

  $tableCount = docker @mysqlArgs --execute 'SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE();'
  if ($LASTEXITCODE -ne 0 -or $tableCount -ne '0') { throw '비어 있는 로컬 검증 DB가 필요합니다.' }

  $schemaFiles = @(
    'src/main/resources/db/schema.sql',
    'src/main/resources/db/constraints/V001__common_constraints.sql'
  )
  foreach ($schemaFile in $schemaFiles) {
    $containerFile = "/tmp/$(Split-Path -Leaf $schemaFile)"
    docker cp $schemaFile "stockflow-114-mysql:$containerFile"
    if ($LASTEXITCODE -ne 0) { throw "SQL 파일 복사 실패: $schemaFile" }
    docker @mysqlArgs --execute "SOURCE $containerFile;"
    if ($LASTEXITCODE -ne 0) { throw "스키마 초기화 실패: $schemaFile" }
  }

  docker @mysqlArgs --execute @'
SELECT table_name, column_name, is_nullable
  FROM information_schema.columns
 WHERE table_schema = DATABASE()
   AND ((table_name = 'payment' AND column_name = 'checkout_redirect_url')
     OR (table_name = 'refund' AND column_name = 'portone_idempotency_key'));
SELECT constraint_name, constraint_type
  FROM information_schema.table_constraints
 WHERE constraint_schema = DATABASE()
   AND table_name = 'payment'
   AND constraint_name IN ('chk_payment_provider_code_code', 'fk_payment_provider_code');
'@
  if ($LASTEXITCODE -ne 0) { throw '로컬 스키마 상태 확인 실패' }
}
```

작업자가 `refund  portone_idempotency_key  NO`와 `chk_payment_provider_code_code  CHECK`를 확인했다. 로컬 DB에서 시연 DB의 부분 적용 상태가 재현됐다.

## 11. 로컬 논리 백업과 복원 검증

로컬 `stockflow_114_lab`에 가상 점주 한 건을 넣고 `mysqldump`로 백업한다. PC 임시 폴더로 복사한 SQL을 같은 로컬 컨테이너의 별도 스키마 `stockflow_114_restore`에 복원한다. 새 스키마에서 가상 점주 한 건과 기존 결제사 `CHECK`가 돌아왔는지 확인한다. [MySQL 논리 백업 복원](https://dev.mysql.com/doc/refman/8.4/en/reloading-sql-format-dumps.html)

```powershell
& {
  $lab = 'stockflow-114-mysql'
  if (-not $stockflowLabPassword) { throw '09절의 PowerShell 창에서 실행하세요.' }
  $port = docker port $lab 3306/tcp
  if ($LASTEXITCODE -ne 0 -or $port -ne '127.0.0.1:13314') { throw '지정한 로컬 실습 컨테이너가 아닙니다.' }

  $execArgs = @('exec', '--env', "MYSQL_PWD=$stockflowLabPassword", $lab)
  $mysqlArgs = $execArgs + @('mysql', '--user=root', '--batch', '--skip-column-names')
  docker @mysqlArgs --execute 'CREATE DATABASE IF NOT EXISTS stockflow_114_restore;'
  if ($LASTEXITCODE -ne 0) { throw '복원 스키마 생성 실패' }
  $restoreTables = docker @mysqlArgs --execute "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'stockflow_114_restore';"
  if ($LASTEXITCODE -ne 0 -or $restoreTables -ne '0') { throw '빈 복원 스키마가 필요합니다.' }

  docker @mysqlArgs --database=stockflow_114_lab --execute @'
INSERT INTO owner (email, signup_method, password_hash, display_name, created_at, updated_at)
SELECT 'restore-check@example.test', 'EMAIL', 'fixture-only', 'Restore Check', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
 WHERE NOT EXISTS (SELECT 1 FROM owner WHERE email = 'restore-check@example.test');
'@
  if ($LASTEXITCODE -ne 0) { throw '가상 점주 생성 실패' }

  docker @execArgs mysqldump --user=root --single-transaction --no-tablespaces --set-gtid-purged=OFF `
    --result-file=/tmp/stockflow-114-before-contract.sql stockflow_114_lab
  if ($LASTEXITCODE -ne 0) { throw '로컬 DB 백업 실패' }
  $dump = Join-Path $env:TEMP "stockflow-114-before-contract-$([guid]::NewGuid()).sql"
  docker cp "${lab}:/tmp/stockflow-114-before-contract.sql" $dump
  if ($LASTEXITCODE -ne 0 -or (Get-Item -LiteralPath $dump).Length -eq 0) { throw '백업 파일 저장 실패' }
  docker cp $dump "${lab}:/tmp/stockflow-114-restore-input.sql"
  if ($LASTEXITCODE -ne 0) { throw '복원 파일 복사 실패' }

  docker @mysqlArgs --database=stockflow_114_restore --execute 'SOURCE /tmp/stockflow-114-restore-input.sql;'
  if ($LASTEXITCODE -ne 0) { throw '로컬 백업 복원 실패' }
  $result = @(docker @mysqlArgs --database=stockflow_114_restore --execute @'
SELECT COUNT(*) FROM owner WHERE email = 'restore-check@example.test';
SELECT constraint_name FROM information_schema.table_constraints
 WHERE constraint_schema = DATABASE() AND table_name = 'payment'
   AND constraint_name IN ('chk_payment_provider_code_code', 'fk_payment_provider_code');
'@)
  if ($LASTEXITCODE -ne 0 -or $result.Count -ne 2 -or $result[0] -ne '1' -or
      $result[1] -ne 'chk_payment_provider_code_code') { throw '복원 데이터 또는 제약이 예상과 다릅니다.' }
  'Local restore: 1 fixture owner and legacy provider CHECK verified'
}
```

로컬 SQL 복원에서 가상 점주 한 건과 기존 결제사 `CHECK`를 확인했다. RDS 스냅샷 복원 검증은 보류 상태다.

```text
Local restore: 1 fixture owner and legacy provider CHECK verified
```

## 12. 로컬에서 PortOne 정리 재개 검증

별도 PowerShell 창에서 로컬 `stockflow_114_lab`만 대상으로 저장소의 `portOneSchema` 정리·검증 작업을 순서대로 실행한다. 같은 창에서 임시 DB 비밀번호를 `$stockflowLabPassword`에 준비하고 실행을 마치면 창을 닫는다. `stockflow_114_restore`는 비교용으로 유지한다.

```powershell
$env:DB_URL = 'jdbc:mysql://127.0.0.1:13314/stockflow_114_lab?sslMode=DISABLED&allowPublicKeyRetrieval=true'
$env:DB_USERNAME = 'stockflow_114'
$env:DB_PASSWORD = $stockflowLabPassword
.\gradlew.bat --offline --no-daemon portOneSchema --args=contract
if ($LASTEXITCODE -ne 0) { throw '로컬 PortOne 정리 실패' }
.\gradlew.bat --offline --no-daemon portOneSchema --args=verify
if ($LASTEXITCODE -ne 0) { throw '로컬 PortOne 검증 실패' }
```

로컬 MySQL 8.4.13에서 `contract`와 `verify`를 실행했다. 두 Gradle 작업이 성공했다. 정리한 DB에서 `fk_payment_provider_code` 외래 키와 `KAKAOPAY`, `TOSS_PAY`, `TOSS_PAYMENTS` 세 기준 코드를 확인했다. 복원 스키마에는 기존 `chk_payment_provider_code_code`가 유지됐다.

```text
PortOne schema phase completed: contract
PortOne schema phase completed: verify
```

## 보관 · 13단계 시연 DB 정리 적용 검토

2026-12-10 작업을 중단했다. 12절까지의 로컬 검증 기록은 보존한다. 시연 DB에 `contract`를 적용하는 13단계는 미실행 상태로 보관한다.

재개 시점에 시연 이용자와 배포 작업 유무, 구버전의 결제 쓰기·직접 복귀 기간 종료, 02절의 미확정 건수를 다시 확인한다. 03절의 RDS 수동 스냅샷은 보존했다. 실제 RDS 스냅샷 복원 시험은 비용 때문에 보류했다. [시연 환경 중지·복구](aws-demo-operations.md)

### 13-A. SSH 재접속 후 시연 서비스 상태 확인

작업자는 전날 터미널만 닫았고 EC2와 RDS 중지 절차는 실행하지 않았다고 확인했다. 시연 EC2에 다시 접속한 뒤 기존 컨테이너와 미인증 API 응답을 조회한다.

```bash
cd ~/stockflow-demo && (
  sudo docker compose ps --all --format '{{.Service}}: {{.State}}' backend redis &&
  curl --silent --show-error --noproxy '*' --max-time 5 --output /dev/null \
    --write-out '/api/auth/me: %{http_code} %{content_type}\n' http://127.0.0.1:8080/api/auth/me
)
```

재접속 후 작업자가 `backend: running`, `redis: running`, 미인증 `/api/auth/me: 401 application/json`을 확인했다.

### 13-B. 시연 DB 미확정 건수 재조회

시연 EC2에서 [TLS MySQL 접속 절차](issue-84-aws-demo-cicd.md#14-1-시연-db의-v004-적용-여부-조회)로 RDS에 접속해 [02절의 두 집계](#02-portone-정리-재개-전-미확정-건-확인)를 다시 실행했다. 작업자가 시연 DB `stockflow`에서 `pending_payments = 0`, `unresolved_refunds_without_key = 0`을 확인했다.

### 13-C. 시연 DB 변경 시간과 복귀 조건 확인

담당자가 시연 이용·배포 없음, 구버전 직접 복귀 불필요, 03절 수동 스냅샷 `Available`을 확인했다.

### 13-D. 시연 DB에 PortOne 정리 적용

EC2 셸에서 실행 중인 백엔드의 JAR과 TLS 접속 설정을 사용했다. 작업자가 `PortOne schema phase completed: contract` 출력을 확인했다.

```bash
cd ~/stockflow-demo && sudo docker compose exec backend /bin/bash -euc '
  [[ "$DB_URL" == jdbc:mysql://*.ap-southeast-2.rds.amazonaws.com:3306/stockflow\?* &&
     "$DB_URL" == *sslMode=VERIFY_IDENTITY* ]] || {
    echo "중단: 시연 DB 주소 또는 TLS 설정을 확인하세요." >&2
    exit 1
  }
  export DB_USERNAME=admin
  IFS= read -rsp "RDS admin password: " DB_PASSWORD
  printf "\n"
  export DB_PASSWORD
  java -Dloader.main=com.stockflow.stockflow._core.config.PortOneSchema \
    -cp /app/app.jar org.springframework.boot.loader.launch.PropertiesLauncher contract
'
```

### 13-E. 정리 후 결제사 제약과 기준 코드 확인

13-B와 같은 TLS 접속으로 시연 RDS의 `stockflow`에서 실행한다.

```sql
SELECT constraint_name, constraint_type
  FROM information_schema.table_constraints
 WHERE table_schema = DATABASE()
   AND table_name = 'payment'
   AND constraint_name IN ('chk_payment_provider_code_code', 'fk_payment_provider_code');

SELECT code FROM payment_provider_code ORDER BY code;
```

첫 조회에서 `fk_payment_provider_code / FOREIGN KEY` 한 행만 반환되어 기존 결제사 CHECK 제거를 확인했다. 두 번째 조회에서는 `KAKAOPAY`, `TOSS_PAY`, `TOSS_PAYMENTS` 세 행을 확인했다. [시연 DB 전환 결과 캡처](../qa/infrastructure/issue-114/step-13-portone-contract-verified.png)

**접속 오류** · 앱 계정 `stockflow_app`으로 접속할 때 MySQL이 `ERROR 1045 (28000)`를 반환했다. 인증 단계에서 실패해 조회문은 실행되지 않았다. 입력한 비밀번호와 계정의 일치 여부는 확인되지 않았다. 13-B에서 사용한 `admin` 계정으로 TLS 접속한 뒤 위 조회를 진행한다.

## 14. 실행 중인 백엔드의 PortOne 환경변수 확인

작업자가 실행 중인 백엔드에서 PortOne 환경변수 네 개를 조회했고 모두 `missing`이었다.

## 15. 시연 백엔드 환경 파일에 테스트 채널 설정

작업자가 EC2의 `~/stockflow-demo/backend.env`에서 14절의 네 변수 모두 중복 없이 값이 설정된 것(`set`)을 확인했다.

## 16. 현재 배포 이미지로 백엔드 재생성

작업자가 [#89의 백엔드 재생성 절차](issue-89-demo-email-social-login.md#04-현재-배포-이미지로-백엔드-재생성)로 현재 릴리스 이미지를 유지해 백엔드를 재생성했다. 미인증 `/api/auth/me`는 `401`을 반환했고 새 컨테이너에서 PortOne 환경변수 네 개 모두 `set`을 확인했다.

## 17. 카카오페이 테스트 결제창 열기

결제 전 점주 계정은 **구매 이력 없음**, 만료 시각은 **없음**이었다. 시연 `/billing`에서 카카오페이를 선택해 결제창을 열자 “일시적으로 오류가 발생했어요”와 네트워크 확인 안내가 표시됐다. [카카오페이 오류 화면](../qa/infrastructure/issue-114/step-17-kakaopay-checkout-error.png)

같은 창에서 **확인**을 누르자 새 결제 요청 없이 QR 결제 화면이 표시됐다. 브라우저 콘솔에서 해당 시점의 QR 상태는 `READY`, 만료 여부는 `false`였다. 최초 오류 안내의 원인은 미확인이다. [QR을 제외한 결제창 증빙](../qa/infrastructure/issue-114/step-17-kakaopay-qr-ready.png)

### 17-B. 결제창에서 돌아온 뒤 카카오페이 거래 결과

결제 내역과 상세에서 카카오페이 1번 결제(9,900원)가 **결제 실패 · 이용권 미부여**로 표시됐다. 현재 이용권은 결제 전과 동일하게 구매 이력과 만료 시각이 없었다. 상세에는 연결된 이용권과 확정된 환불 이력이 없고 새 환불 요청은 불가로 표시됐다. [결제 실패 및 이용권 미부여 증빙](../qa/infrastructure/issue-114/step-17-kakaopay-failed-no-entitlement.png)

상단 안내는 사라져 정확한 문구를 확인하지 못했다. 결제 상세에는 실패 사유 코드가 없어 사용자 취소·QR 만료·PG 승인 거절 중 어느 사유인지 확정하지 않았다.

### 17-C. PortOne 거래 상태 대조

관리자 콘솔의 **통합 조회 → 통합 결제**에서 기준 시각을 **결제 요청 시각**으로 선택한다. **필터 → 결제모드 → 테스트 결제**를 체크하고 해당 시간대의 카카오페이 9,900원 거래를 검색한다. 거래 상태와 표시된 사유를 확인한다. [PortOne V2 결제 내역 조회 안내](https://developers.portone.io/opi/ko/console/guide/payments?v=v2)

작업자가 확인한 PortOne 실패 사유는 “사용자가 프로세스를 중단하였습니다.”였다. 1번 결제는 사용자 중단으로 판정했고, StockFlow에서 이용권 미부여를 확인했다. 최초 QR 화면의 오류 안내 원인은 확인되지 않았다.

## 18. 카카오페이 테스트 승인 및 이용권 부여

작업자가 카카오페이 단건 테스트 CID `TC0ONETIME`을 확인했다. 이번 시도에서도 결제창에 일시 오류 안내가 표시됐다. StockFlow에서 2번 결제 9,900원은 **승인 완료**, 현재 이용권은 **이용 중**으로 확인했다. 부여된 기간은 화면 기준 2026-12-11 10:31부터 2027-01-10 10:31까지다. 환불 전 상세에는 확정된 환불 이력이 없고 새 환불 요청 자격은 **가능**으로 표시됐다. [승인 및 이용권 기간 증빙](../qa/infrastructure/issue-114/step-18-kakaopay-approved-entitlement.png) · [카카오페이 테스트 CID 안내](https://developers.kakaopay.com/forum/t/topic/1100)

## 19. 카카오페이 전액 환불과 이용권 원복 확인

StockFlow에서 카카오페이 2번 결제(9,900원)의 결제 상태는 **승인 완료**, 환불 상태는 **환불 완료**, 새 환불 요청 자격은 **불가**로 확인했다. 현재 이용권은 **이용 중**에서 **만료**로 바뀌었고, 최종 만료 시각은 2027-01-10 10:31에서 **없음**으로 돌아갔다. 결제 상세에는 당시 부여된 30일 기간이 이력으로 남았다. [환불 및 이용권 원복 증빙](../qa/infrastructure/issue-114/step-19-kakaopay-refund-entitlement.png)

## 20. 토스페이 테스트 결제창 확인

토스페이 테스트 결제를 시도하자 “팝업 차단을 해제해 주세요.”라는 알림이 표시됐다. 이후 작업자가 토스페이 결제창이 열린 것을 확인했다.

### 20-A. 토스페이 사용자 취소와 이용권 미부여 확인

작업자가 확인한 StockFlow 상단 문구와 토스페이 결제 상태는 모두 **결제 실패**였다. 해당 결제에는 이용권이 부여되지 않았고, 현재 이용권은 시도 전과 동일하게 **만료 / 최종 만료 시각 없음**이었다.

### 20-B. PortOne 실패 사유 대조

[17-C의 테스트 거래 조회 절차](#17-c-portone-거래-상태-대조)로 작업자가 확인한 토스페이 실패 사유는 “사용자가 결제를 취소하였습니다”였다. StockFlow의 결제 실패·이용권 미부여와 대조해 사용자 취소 사례로 기록했다.

## 21. 토스페이 테스트 승인 및 이용권 부여

StockFlow에서 토스페이 4번 결제 9,900원의 **승인 완료**를 확인했다. 현재 이용권은 **만료 / 최종 만료 시각 없음**에서 **이용 중**으로 바뀌었다. 4번에 부여된 기간은 화면 기준 2026-12-11 10:58부터 2027-01-10 10:58까지이며 현재 이용권의 최종 만료 시각과 일치한다. 환불 전 상세에는 확정된 환불 이력이 없고 새 환불 요청 자격은 **가능**으로 표시됐다. 같은 내역에서 3번 토스페이 건은 **결제 실패 / 미부여**로 확인됐다. [승인 및 이용권 기간 증빙](../qa/infrastructure/issue-114/step-21-tosspay-approved-entitlement.png) · [토스페이 테스트 환경 안내](https://docs-pay.toss.im/faq-v2)

## 22. 토스페이 전액 환불과 이용권 원복 확인

StockFlow의 토스페이 4번 결제(9,900원) 상세에서 결제 상태 **승인 완료**, 환불 상태 **환불 완료**, 새 환불 요청 자격 **불가**를 확인했다. 현재 이용권은 **이용 중 → 만료**, 최종 만료 시각은 **2027-01-10 10:58 → 없음**으로 구매 전 상태에 돌아갔다. 결제 상세에는 당시 부여한 30일 기간이 이력으로 남았다. [토스페이 환불 및 이용권 원복 증빙](../qa/infrastructure/issue-114/step-22-tosspay-refund-entitlement.png)

카카오페이와 토스페이 모두 시연 환경에서 승인·이용권 부여, 사용자 취소·미부여, 전액 환불·이용권 원복을 확인했다. 사용자 취소와 별개로 결제사가 승인을 거절한 경우의 실패 반환은 시연 환경에서 미검증이다.

## 23. 승인 거절 재현 범위와 대체 검증

| 시연 채널 | 공식 안내에서 확인한 범위 |
|---|---|
| 카카오페이 단건 `TC0ONETIME` | 카카오페이는 이 CID로 카드사 등 원천사의 승인 실패를 확인할 수 없다고 답변했다. API 요청 오류는 별도 범위다. [카카오페이 개발자 포럼 답변](https://developers.kakaopay.com/forum/t/topic/1061) |
| 토스페이 직접 연동 `TOSS_PAY` | 테스트 가이드는 정상 승인, 구매자 중단, 콜백 누락 복구, 환불을 안내한다. 현재 채널의 9,900원 단건 결제에서 원천사 거절을 유도하는 공식 입력값은 확인하지 못했다. [토스페이 테스트 시나리오](https://docs-pay.toss.im/tutorial/step-6) · [PortOne 토스페이 V2](https://developers.portone.io/opi/ko/integration/pg/v2/tosspay-v2?v=v2) |

로컬에서 PortOne 조회가 각 채널의 9,900원 거래에 `FAILED`를 반환하도록 설정했다. 두 채널 모두 StockFlow가 `FAILED / PAYMENT_DECLINED`를 반환하고 승인 처리를 호출하지 않았다. 실패 트랜잭션에서 처리 중 참조를 해제하고 이용권을 지급하지 않는 검증도 통과했다. 이 결과는 백엔드 단위 테스트이며 시연 HTTPS 실패 복귀 화면은 미검증이다.

```powershell
.\gradlew.bat test --offline --tests '*billing.service.PaymentServiceTest' --tests '*billing.service.PaymentTransactionsTest'
```

실행 결과는 서비스 테스트 24건, 트랜잭션 테스트 14건 통과이며 실패·오류·건너뜀은 각각 0건이다.
