# 배포 DB 스키마 운영

## 신규 DB 준비 및 기존 DB 변경

시연·운영의 신규 DB에는 [초기 스키마](../../src/main/resources/db/schema.sql)와 [공통 제약 SQL](../../src/main/resources/db/constraints/)을 순서대로 적용한 뒤
애플리케이션을 기동합니다. [DB 환경과 스키마 관리](../database-design.md#db-환경과-스키마-관리)

기존 DB는 인증 요청을 중단한 뒤 [V014](../../src/main/resources/db/migration/V014__account_uuid.sql)를 적용합니다. `owner`와 `staff` 각각 전체 행 수와 서로 다른 `account_uuid` 수가 같고 [컬럼 제약](../database-design.md#컬럼과-제약)이 일치하는지 확인합니다. 중단 시 완료된 구문을 제외하고 재개합니다. 전체 인증 서버를 교체한 뒤 요청을 재개합니다. UUID가 없는 기존 세션은 재로그인이 필요합니다.

점원 인증 버전 `staff.auth_version`은 신규 DB의 `schema.sql`에 포함되어 있으므로 신규 DB에는 `migration/V004`를 추가 적용하지 않습니다.
기존 DB에 해당 컬럼이 없다면 [migration/V004](../../src/main/resources/db/migration/V004__staff_auth_version.sql)를 한 번 수동 적용합니다.
`ddl-auto=validate` 환경은 애플리케이션 기동 전에 선적용해야 합니다.
인증 버전 정보가 없는 기존 점원 세션은 재로그인이 필요합니다. 구버전 서버가 인증 요청을 처리하지 않도록 전체 인증 서버를 새 코드로 교체해야 합니다.

기존 시연·운영 DB는 [V005 SQL](../../src/main/resources/db/migration/V005__stock_receipt_request.sql)을 수동 적용합니다. 테이블이 [실입고 요청 스키마](../database-design.md#stock_receipt_request--실입고-요청)와 일치하는지 확인한 뒤 `ddl-auto=validate`로 애플리케이션을 기동합니다.

공통 제약 SQL이 중간에 실패하면 MySQL의 암묵적 커밋으로 앞선 구문이 이미 적용됐을 수 있습니다. 기동 로그에서 실패한 버전과 제약을 확인한 뒤
`information_schema`에서 실제 적용 상태를 대조합니다. 공용 개발에서는 `common_schema_history`에서 실패한 버전의 성공 이력 여부도 확인합니다.
원인을 해결한 뒤 공용 개발 앱을 재기동하고 미적용 구문만 실행된 뒤 성공 이력이 기록되는지 확인합니다. 시연·운영에서는 검토된 복구 SQL을 배포 단계에서 적용한 후
앱을 기동해 검증합니다. 성공 이력을 임의로 등록하거나 버전 SQL 전체를 일괄 재실행하지 않습니다.

발주 단위 저장 기능을 배포할 때는 기존 시연·운영 DB에서 `purchase_order_line.base_unit` 컬럼과 `ck_purchase_order_line_base_unit` 제약의 존재·정의를 앱 기동 전에 확인합니다.
[V006 SQL](https://github.com/heebaek200/stockflow/blob/a38f18fa37de2dd1c3ff7870c31bcbeeb4433cad/src/main/resources/db/migration/V006__purchase_order_line_base_unit.sql)에서 누락된 구문만 적용합니다. 이전 발주용 V005로 적용한 구문도 건너뜁니다. 기존 정의가 SQL과 다르면 적용을 중단하고 확인합니다.

<a id="handover-board"></a>

### 인수인계 게시판

기존 DB에 인수인계 테이블이 모두 없으면 [테이블 추가 V010](https://github.com/heebaek200/stockflow/blob/main/src/main/resources/db/migration/V010__handover_board.sql) → [기본 제약 V004](https://github.com/heebaek200/stockflow/blob/main/src/main/resources/db/constraints/V004__handover_board_checks.sql) 순서로 적용합니다.
삭제 실행자 정보가 없는 기존 DB는 [삭제 실행자 컬럼·FK V012](https://github.com/heebaek200/stockflow/blob/main/src/main/resources/db/migration/V012__handover_delete_actor.sql) → [삭제 실행자 CHECK V006](https://github.com/heebaek200/stockflow/blob/main/src/main/resources/db/constraints/V006__handover_delete_actor_checks.sql) 순서로 적용합니다. 신규 DB는 초기 스키마와 공통 제약을 적용합니다.
기동 전 두 테이블의 삭제 실행자 컬럼·FK와 활성 CHECK 5개를 원본 SQL과 대조합니다. 일부만 적용됐거나 정의가 다르면 누락과 불일치를 확인한 뒤 적용합니다.

<a id="stock-mail-schema"></a>

### 재고 메일 스키마

기존 시연·운영 DB에는 [컬럼 추가 V011](../../src/main/resources/db/migration/V011__stock_mail_snapshot.sql) → [공통 제약 V005](../../src/main/resources/db/constraints/V005__stock_mail_snapshot_checks.sql) 순서로 적용합니다. 신규 DB에는 초기 스키마와 공통 제약만 적용합니다. 기동 전 네 컬럼과 활성 CHECK를 [발송 데이터 설계](../database-design.md#email-delivery) 및 SQL과 대조합니다. 일부만 적용됐거나 기존 정의가 다르면 누락과 불일치를 확인한 뒤 적용합니다.

<a id="email-delivery-review"></a>

### 이메일 접수 상태 확인

SMTP 처리 시간 이후에도 남아 있는 선점 건을 확인합니다.

```sql
SELECT notification_id
     , last_attempt_at
  FROM email_delivery
 WHERE status = 'PENDING'
   AND attempt_count > 0
 ORDER BY last_attempt_at
        , notification_id
```

`notification_id`와 `last_attempt_at`(UTC)을 기준으로 애플리케이션 로그와 SMTP 발송 이력을 대조해 접수 여부를 확인합니다. 접수 여부를 확인할 수 없는 건은 상태와 시도 이력을 보존합니다.

## PortOne DB 전환

MySQL 8.4에서 대상 DB를 백업하고 `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`에 해당 환경의 접속 정보를 설정합니다.
기존 DB의 결제사 CHECK와 공용 개발의 `common_schema_history`를 확인합니다. PR #53의 수정된 V001이 이미 적용됐다면 실제 스키마와 이력을 대조하고 적용을 보류합니다.
신규 DB에서는 먼저 `schema.sql`과 원본 V001을 적용합니다.

| 단계 | PowerShell 명령 | 완료 조건 |
|---|---|---|
| 확장 | `.\gradlew.bat portOneSchema --args=expand` | 구버전과 신버전이 기동하고 기존 쓰기가 유지된다. |
| 전환 | `.\gradlew.bat portOneSchema --args=verify` | 신버전 기동과 구버전 복귀를 확인한다. 새 PortOne 결제 쓰기는 정리 이후에 연다. |
| 정리 | `.\gradlew.bat portOneSchema --args=contract` | 기존 버전의 쓰기와 복귀 기간이 끝난 뒤 실행한다. 완료하면 새 앱에서 기동 및 스키마를 재확인한다. |

단계는 실제 컬럼·인덱스·제약과 기준 코드로 적용 상태를 판별하고 완료한 구문을 건너뜁니다. 잠금 대기가 제한을 넘거나 예상과 다른 정의를 만나면 중단됩니다. 원인을 해결한 뒤 같은 단계를 다시 실행합니다.
MySQL 8.4의 결제사 CHECK 교체에는 테이블 복사가 필요합니다. 정리 단계는 기존 CHECK로 쓰기를 보호하는 동안 대체 외래 키를 추가하고, 이후 기존 CHECK를 제거합니다.
미확정 기존 결제나 멱등 키가 없는 미확정 환불이 있으면 정리가 중단됩니다. 정리한 뒤 구버전으로 직접 돌아갈 수 없으므로 폐기 가능한 DB에서 복원 절차를 먼저 확인합니다.

## 점주 탈퇴

기존 시연·운영 DB는 점주 가입과 업무 쓰기를 중지하고, 계정 UUID가 없다면 [V014](../../src/main/resources/db/migration/V014__account_uuid.sql)를 먼저 적용한다. 이어서 [V015](../../src/main/resources/db/migration/V015__owner_withdrawal.sql)를 적용한 뒤 새 서버를 기동한다. V015는 점주 인증 버전 컬럼이 없으면 추가하고, 기존 점주 ID와 다음 ID 발급 번호를 `owner_identity`에 이전하며 업무 이력의 외래 키를 새 기준으로 연결한다.

Hibernate로 만든 기존 공용 개발 DB는 V015가 사용하는 기존 외래 키의 이름을 실제 DB와 먼저 대조한다. 이름이 다르면 적용본의 `DROP FOREIGN KEY` 대상에 실제 이름을 사용한 뒤 실행한다. 신규 DB에는 초기 스키마와 공통 제약을 적용한다.

V015 적용 전 대상 DB를 백업한다. `DELIMITER`를 처리하는 MySQL 클라이언트에서 `CREATE ROUTINE`·`ALTER ROUTINE`·`EXECUTE` 권한을 가진 마이그레이션 계정으로 SQL 파일을 실행한다. 오류가 나면 앱과 배치의 쓰기 중지를 유지한 채 오류 원인을 해결하고 같은 파일을 처음부터 다시 실행한다. 이미 옮긴 외래 키는 건너뛰고, 삭제 뒤 추가하지 못한 외래 키는 다시 만든다.

재실행이 끝나면 `owner.id`의 외래 키 대상이 `owner_identity.id`인지, `owner_social_identity.owner_id`가 `owner.id`를 참조하는지, 스크립트의 업무 이력 외래 키가 모두 `owner_identity.id`를 참조하는지 확인한다. 점주 ID와 발급 순서까지 검증한 뒤 새 서버를 기동한다. 원인을 해결할 수 없으면 쓰기 중지를 유지하고 백업 복구 절차를 따른다.
