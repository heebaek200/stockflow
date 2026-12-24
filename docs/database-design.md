# 데이터베이스 설계서 및 ERD

## 도메인별 테이블 수

| 도메인 | 테이블 수 |
|---|---:|
| 계정·점포 | 10 |
| 품목·재고·발주 | 11 |
| 추천·분석 | 5 |
| 결제·이용권·알림 | 6 |
| 점주 게시판 | 2 |
| 점포별 인수인계 게시판 | 2 |
| **합계** | **36** |

<a id="db-환경과-스키마-관리"></a>

## DB 환경과 스키마 관리

| 환경 | DBMS | Hibernate `ddl-auto` | 적용 순서 |
|---|---|---|---|
| 개인 개발·CI | Docker MySQL 8.4 | 폐기 가능한 DB에서만 `create` | Hibernate로 생성 → 공통 제약 SQL → 검증 |
| 공용 개발 | Amazon RDS for MySQL 8.4 | `update` | 기존 DB에 `account_uuid`가 없으면 앱 최초 기동 전 [V014 적용](deployment/db-schema-operations.md#신규-db-준비-및-기존-db-변경) → Hibernate로 갱신 → 공통 제약 SQL → 검증 |
| 시연·운영 | 환경별 Amazon RDS for MySQL 8.4 | `validate` | 검토한 스키마 SQL → 공통 제약 SQL → 검증 → 앱 기동 |

- 공용 개발·시연·운영 DB와 접속 계정은 환경별로 분리한다. H2를 사용하지 않는다.
- 공통 제약 SQL은 `src/main/resources/db/constraints/`에서 `V002__add_item_check.sql`처럼 `V`와 세 자리 이상 숫자 버전, 구분자 `__`, 영문 설명을 붙여 관리하며, 숫자 버전 순으로 적용한다. 생성 컬럼과 관련 고유 제약, 외부 식별자의 콜레이션, 행 내부의 `CHECK`는 이 SQL에서 관리한다. 공용 개발 DB는 미적용 버전만 실행하고 검증을 통과한 버전의 파일명과 체크섬을 `common_schema_history`에 기록한다. 적용한 파일은 체크섬을 검증하므로 변경 사항은 새 버전 파일에 작성한다. 시연·운영에서 애플리케이션은 배포 전에 적용된 스키마의 정합성을 검증한다. Flyway는 도입하지 않는다.
- 생성 컬럼 `owner.local_email`과 `item.active_name`은 JPA 엔티티의 쓰기 매핑에서 제외하고 필요한 조회에서만 읽기 전용으로 투영한다. Hibernate의 `create`·`update` 대상에 이 컬럼과 관련 고유 인덱스를 넣지 않는다.
- API를 열거나 초기 데이터를 적재하기 전에 `information_schema`에서 생성식, 고유 인덱스, 콜레이션, `CHECK` 정의와 적용 여부를 대조한다. CI의 MySQL 8.4에서 정규화 이메일 및 활성 품목명 중복 거절, 외부 식별자 대소문자 구분, `CHECK` 위반 거절을 검증한다.
- MySQL 8.0의 기존 데이터나 스키마를 보존해 이전하는 경우, 8.4 호환성 사전 점검과 복제 환경의 접속·스키마·초기 데이터 검증을 먼저 수행한다.

### PortOne 스키마 전환

공용 개발·시연·운영 DB의 기존 데이터를 보존하며 서비스 중단 없이 전환한다.

| 단계 | 적용 기준 |
|---|---|
| 사전 확인 | 실제 제약·컬럼·적용 이력과 기존 결제·환불 데이터를 확인한다. 적용된 `V001`의 기준을 보존하고 변경을 후속 버전으로 관리한다. 기존 직접 연동 거래를 `TOSS_PAY`로 일괄 변환하지 않는다. |
| 확장·전환 | 구버전이 계속 기동하고 기존 데이터를 읽고 쓸 수 있는 변경을 먼저 적용한다. 기존 환불이 있으면 키를 채우기 전에 변환 대상을 확인하고 중복을 검사한다. 전환 중 신버전 기동과 구버전 복귀를 검증한다. |
| 정리 | 구버전 사용과 복귀가 끝난 뒤 환불 키를 필수로 만들고 기존 URL 컬럼을 제거한다. 결제사 외래 키를 추가한 후 기존 CHECK를 제거한다. 기존 DB 전환 결과와 신규 DB 스키마를 대조하고, 폐기 가능한 MySQL 8.4에서 부분 실패 후 재실행과 잠금 대기를 검증한다. |

단계별 실행과 확인 방법은 [PortOne DB 전환](deployment/db-schema-operations.md#portone-db-전환)을 따른다.

## DB 공통 정책

| 항목 | 기준 |
|---|---|
| 테이블·컬럼 | 테이블은 단수형 `snake_case`로 작성한다. 컬럼은 `snake_case`, 기본키는 `id`, 외래키는 `store_id`처럼 참조 대상을 나타내는 이름을 사용한다. |
| 키와 수량 타입 | 기본키·외래키는 `BIGINT`다. 현재고·입고·발주 수량은 품목 기준 단위의 정수로 저장한다. |
| 논리 삭제 | 품목·거래처·발주·점원 계정·점원 배정은 물리 삭제하지 않는다. 삭제된 항목은 활성 목록과 신규 선택에서 제외하고 기존 이력에서 참조할 수 있게 한다. 점원 계정·배정의 삭제는 다음 요청부터 접근 검사에 반영한다. |
| 이력 보존 | 재고 변경·결제·환불은 이력으로 보존한다. 정정·취소 시 과거 내역을 삭제하지 않고 변경분과 대상을 추적할 수 있게 한다. |
| 감사 정보 | 일반 관리 데이터에 생성·수정 일시를 저장한다. 재고 정정·실사·권한 변경에는 변경 일시와 작업자를 기록한다. |
| 시간 | 업무 시간대는 UTC+09:00으로 고정한다. 영업일·발주일은 `DATE`, 설정 시각은 `TIME`, 결제·알림·변경의 발생 시각은 UTC 값을 담은 `DATETIME(6)`으로 저장한다. 애플리케이션에서 UTC 변환을 적용하고 화면에는 UTC+09:00으로 표시한다. |

<a id="개발시연-초기-데이터"></a>

## 개발·시연 초기 데이터

[스키마와 제약 검증](#db-환경과-스키마-관리) 후 공용 개발·시연 DB 또는 [개인 시연용 로컬 DB](qa/README.md#개인-포트폴리오-시연)에 [`src/main/resources/db/data.sql`](https://github.com/heebaek200/stockflow/blob/main/src/main/resources/db/data.sql)을 수동 실행한다. 가상 데이터만 사용하며 운영 DB 적재와 앱 기동 시 자동 적재를 금지한다.

수동 테스트 전에는 기존 데이터를 보존하고 **점주 7명·카페 13곳**을 추가한다. 최종 시연 전에는 초기화 직후 같은 `data.sql`을 한 번 더 실행해 DB 전체가 점주 7명·카페 13곳인지 확인한다. 두 번 모두 점주 이메일, 점원 로그인 ID와 [계정별 매장 배정](qa/README.md#초기-데이터-적재)을 동일하게 재현한다.

| 용도 | 점주 | 카페 | 구성 기준 |
|---|---:|---:|---|
| 조원별 테스트·포트폴리오 시연 | 5명 | 10곳 | 1~5번 점주에게 각각 신규 매장 1곳과 60일치 이력이 있는 기존 매장 1곳을 배정한다. 점원 2명은 각 점주의 기존 매장에서 근무한다. |
| 공통 시연 | 2명 | 3곳 | 6번 점주는 신규 매장 1곳을 운영한다. 7번 점주는 3년치 이력이 있는 매장 2곳을 전환해 재고·판매를 구분하며 가상 환불 이력을 보유한다. |

### 데이터 생성과 재실행

- `data.sql`은 일반 Git으로 관리하며 200 KiB 내외를 목표로 한다. 계정·점포·권한·품목·거래처와 추천 경계값, 알림·결제·환불 사례는 `INSERT`로 지정한다.
- 발주·실입고·판매·소비 출고·마감·실사 이력은 최초 적재일과 고정된 생성 규칙에 따라 `INSERT ... SELECT`로 생성한다. 품목별 현재고 수량·버전은 마지막 재고 변동의 `quantity_after`·`balance_version`에서 가져온다.
- [부산 전포1동 가상 카페 표본](technical-validation/demo-area-demand-data.md)을 SQL로 별도 생성한다. `area_usage_reference`에는 일평균 소모량 12건(매출·규모 조합 3개 × 품목 4개)만 저장한다. 표본용 점주·매장·거래 이력은 저장하지 않는다.
- 기존 매장의 원두·우유·시럽은 [신규 공급분](qa/README.md#초기-데이터-적재)과 기존 품목에 같은 상권 자료와 기준 단위를 적용한다. 전환 기간에는 하루 총소모량의 5%를 정수로 내림해 기존 품목에, 나머지를 신규 공급분에 배정한다. 신규 공급분은 당일 소모량만큼 입고하며 분할 입고 시에도 합계를 유지한다.
- 적재는 한 트랜잭션으로 처리한다. 초기 데이터와 무관한 기존 행의 식별자·고유 키와 충돌하거나 실행 중 오류가 발생하면 즉시 중단하고 이번 적재 전체를 롤백한다.
- 초기화 없이 재실행하면 이전에 적재한 초기 데이터임이 확인된 행만 건너뛴다. 최초 적재일과 식별자를 유지하고, 조원이 추가·수정한 계정·점포·업무 기록을 덮어쓰지 않는다.
- 별도 스크립트로 [시연 DB를 초기화](deployment/aws-demo-operations.md#시연-db-초기화)한 뒤에는 재적재일을 기준으로 이력과 이용권을 다시 생성한다. 수동 테스트 중 추가·변경한 기록은 복원하지 않는다.

<a id="초기-데이터-검증-기준"></a>

### 초기 데이터 검증 기준

- 적재일에 초기 점주 7명 모두의 이용권이 유효해야 한다. 같은 매장의 점원 2명에게 [대시보드 조회와 실입고 정정 권한](https://github.com/heebaek200/stockflow/blob/main/docs/business-rules.md#매장별-권한)을 하나씩 나눠 부여한다.
- 재고 부족·과잉 및 이용권 만료 알림, 만료된 이용권과 가상 결제·환불 이력을 포함한다. 초기 알림에 `email_delivery.status = 'PENDING'`인 행을 생성하지 않는다. [환불 검증](https://github.com/heebaek200/stockflow/blob/main/docs/business-rules.md#이용권-결제와-환불)에는 PortOne 테스트 채널에서 승인받은 결제 건을 사용한다.
- 원두·우유·시럽·컵과 판매 상품을 준비한다. 상권 비교 대상 점포·품목별로 `stockflow.recommendation.item-mappings`에 `store-id`(`store.id`), `item-id`(`item.id`), `item-key`(`area_usage_reference.item_key`), `reference-id`(`area_usage_reference.id`)를 한 건씩 지정한다.
- 조원 5명 각각이 적재일에 아래 세 결과를 모두 확인할 수 있어야 한다. [유효 실입고·관측일](business-rules.md#카페-발주량-산정)의 경계값으로 9회·7일, 10회·6일, 10회·7일을 포함한다. AI 설명 생성에 실패해도 산출된 수량과 기본 계산 근거를 표시한다.

| 대상 | 품목 조건 | 추천 출처 |
|---|---|---|
| 신규 매장 | 자체 이력 부족, 비교 가능한 상권 자료 있음 | `AREA_REFERENCE` |
| 기존 매장 | 같은 품목의 유효 실입고 10회 이상, 참조 기간 내 관측 7일 이상 | `STORE_HISTORY` |
| 비교 불가 품목 | 자체 이력 부족, 비교 가능한 상권 자료 없음 | `NONE` |

## 핵심 ERD

```mermaid
erDiagram
    owner_identity ||--o{ staff : creates
    owner ||--o| owner_social_identity : authenticates
    owner_identity ||--o| owner : active_account
    owner_identity ||--o| owner_withdrawal : archives
    owner_identity ||--o{ store : owns
    owner_identity ||--o{ owner_post : writes
    owner_identity ||--o{ owner_post_comment : writes
    owner_post ||--o{ owner_post_comment : receives
    store ||--o{ handover_post : has
    owner_identity o|--o{ handover_post : writes
    owner o|--o{ handover_post : deletes
    staff o|--o{ handover_post : writes
    handover_post ||--o{ handover_post_comment : receives
    owner o|--o{ handover_post_comment : writes
    owner o|--o{ handover_post_comment : deletes
    staff o|--o{ handover_post_comment : writes
    staff ||--|| staff_assignment : belongs_via
    store ||--o{ staff_assignment : has
    staff_assignment ||--o{ staff_assignment_event : logs
    store ||--o{ store_onboarding_step : configures
    store ||--o{ store_usage_day : closes
    store ||--o{ item : owns
    owner_identity ||--o{ supplier : manages
    store ||--o{ purchase_order : records
    supplier ||--o{ purchase_order : supplies
    purchase_order ||--|{ purchase_order_line : contains
    item ||--o{ purchase_order_line : ordered_as
    store ||--o{ stock_receipt : records
    stock_receipt ||--|{ stock_receipt_line : contains
    stock_receipt |o--o| stock_receipt_request : identifies
    item ||--o{ stock_receipt_line : received_as
    store ||--o{ stock_balance : maintains
    item ||--|| stock_balance : tracked_in
    stock_balance ||--o{ stock_movement : has
    stock_movement |o--o| stock_deduction_request : identifies
    stock_balance ||--o{ stocktake : counts
    item ||--o| item_reorder_setting : configures
    store ||--o{ store_season : defines
    item ||--o{ recommendation_snapshot : records
    item ||--o| turnover_setting : defines
    owner_identity ||--o{ payment : makes
    payment_provider_code ||--o{ payment : classifies
    owner o|--o| payment : processing_approval
    owner o|--o| refund : processing_refund
    payment ||--o| entitlement : grants
    payment ||--o{ refund : may_refund
    owner_identity ||--o{ notification : receives
    store o|--o{ notification : concerns
    item o|--o{ notification : concerns
    notification ||--o| email_delivery : dispatches
```

## 컬럼과 제약

- `PK`는 기본키, `FK`는 외래키, `UQ`는 고유 제약이다. 외래키는 참조 대상을 연쇄 삭제하지 않는다.
- 시각 컬럼의 UTC 저장과 한국 업무 날짜는 [DB 공통 정책](#db-공통-정책)을 따른다. 기본값 `—`은 DB 기본값을 지정하지 않는다는 뜻이다.
- 작업자 유형은 `OWNER`, `STAFF`, `SYSTEM`이다. 점주·점원은 자기 유형의 FK만 채우며 시스템은 두 FK를 비운다.
- 테이블별 복합 제약은 각 표 아래에, 저장 enum은 [상태 코드](#상태-코드)에 정의한다.

### `owner_identity` · 점주 ID

`id BIGINT`는 AUTO_INCREMENT 기본 키다. 점포·점원·결제·업무 이력이 이 ID를 참조한다. 탈퇴 후에도 ID는 유지되며 같은 이메일로 재가입하면 별도로 발급한다.

### `owner` · 활성 점주 계정

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `account_uuid` | 계정 생성 식별자 | `VARCHAR(36)` | 불가 | `UUID()` | UQ · 생성 후 불변 |
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · FK `owner_identity.id` |
| `email` | 이메일 | `VARCHAR(254)` | 불가 | — | — |
| `signup_method` | 가입 방식 | `VARCHAR(32)` | 불가 | — | — |
| `local_email` | 직접 가입 이메일 | `VARCHAR(254)` | 허용 | — | UQ · 생성 컬럼 |
| `password_hash` | 비밀번호 해시 | `VARCHAR(255)` | 허용 | — | — |
| `auth_version` | 인증 버전 | `BIGINT` | 불가 | `0` | — |
| `display_name` | 표시 이름 | `VARCHAR(100)` | 불가 | — | — |
| `pending_payment_id` | 결제 준비·결과 확인 중인 결제 | `BIGINT` | 허용 | — | FK `payment.id` |
| `pending_refund_id` | 처리 중인 환불 | `BIGINT` | 허용 | — | FK `refund.id` |
| `created_at` | 생성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |

`local_email`은 직접 가입일 때 `LOWER(TRIM(email))`, 나머지는 `NULL`을 생성한다. `password_hash`는 직접 가입만 필수다. 비밀번호를 변경할 때 `auth_version`을 같은 트랜잭션에서 증가시켜 이전 버전의 세션을 무효화한다. 처리 중 참조는 이 점주 소유 건만 허용하며 둘 중 하나만 설정한다. 갱신은 [결제 처리 트랜잭션](#결제-처리-트랜잭션)을 따른다.

### `owner_withdrawal` · 점주 탈퇴 이력

기존 점주 ID를 PK 겸 FK(`owner_identity.id`)로 사용하고 탈퇴 당시 이메일(`email VARCHAR(254)`), 닉네임(`display_name VARCHAR(100)`), 가입 방식(`signup_method`), 탈퇴 일시(`withdrawn_at DATETIME(6)`)를 저장한다. 같은 트랜잭션으로 `owner`의 활성 계정 행을 삭제한다. 비밀번호와 비밀번호 해시는 이력에 저장하지 않는다. 같은 이메일로 재가입하면 새 ID로 `owner`에 등록되며 기존 업무 이력에는 ‘탈퇴한 점주’가 표시된다.

### `owner_social_identity` · 점주 소셜 식별자

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `owner_id` | 소유 점주 | `BIGINT` | 불가 | — | FK `owner.id` · UQ |
| `provider_code` | 제공자 코드 | `VARCHAR(32)` | 불가 | — | — |
| `provider_subject` | 제공자 계정 식별자 | `VARCHAR(255)` | 불가 | — | `COLLATE utf8mb4_0900_bin` |
| `created_at` | 생성 시각 | `DATETIME(6)` | 불가 | — | — |

`UNIQUE (provider_code, provider_subject)`. `provider_code`는 점주의 `signup_method`와 같아야 한다.

### `staff` · 점원

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `account_uuid` | 계정 생성 식별자 | `VARCHAR(36)` | 불가 | `UUID()` | UQ · 생성 후 불변 |
| `owner_id` | 소유 점주 | `BIGINT` | 불가 | — | FK `owner_identity.id` |
| `login_id` | 로그인 ID | `VARCHAR(64)` | 불가 | — | UQ |
| `password_hash` | 비밀번호 해시 | `VARCHAR(255)` | 불가 | — | — |
| `auth_version` | 인증 버전 | `BIGINT` | 불가 | `0` | — |
| `display_name` | 표시 이름 | `VARCHAR(100)` | 불가 | — | — |
| `deleted_at` | 삭제 시각 | `DATETIME(6)` | 허용 | — | — |
| `created_at` | 생성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |

### `store` · 점포

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `owner_id` | 소유 점주 | `BIGINT` | 불가 | — | FK `owner_identity.id` |
| `name` | 이름 | `VARCHAR(100)` | 불가 | — | — |
| `area_code` | 상권 지역 코드 | `VARCHAR(64)` | 허용 | — | — |
| `sales_band` | 매출 구간 코드 | `VARCHAR(32)` | 허용 | — | — |
| `size_band` | 매장 규모 구간 코드 | `VARCHAR(32)` | 허용 | — | — |
| `stock_alert_time` | 재고 알림 시각 | `TIME` | 불가 | `09:00` | 업무 시간대 |
| `stock_header_enabled` | 헤더 재고 알림 사용 | `BOOLEAN` | 불가 | `true` | — |
| `stock_email_enabled` | 이메일 재고 알림 사용 | `BOOLEAN` | 불가 | `true` | — |
| `created_at` | 생성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |

상권 매칭에는 지역·매출 수준·매장 규모가 모두 필요하다.

### `staff_assignment` · 점원 배정

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `staff_id` | 점원 | `BIGINT` | 불가 | — | FK `staff.id` · UQ |
| `store_id` | 점포 | `BIGINT` | 불가 | — | FK `store.id` |
| `can_view_dashboard` | 대시보드 조회 권한 | `BOOLEAN` | 불가 | `false` | — |
| `can_correct_receipt` | 실입고 정정 권한 | `BOOLEAN` | 불가 | `false` | — |
| `deleted_at` | 삭제 시각 | `DATETIME(6)` | 허용 | — | — |
| `created_at` | 생성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |

점원과 점포의 점주가 같아야 한다. 계정과 최초 배정은 같은 트랜잭션에서 생성한다.

### `staff_assignment_event` · 배정 변경 이력

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `assignment_id` | 점원 배정 | `BIGINT` | 불가 | — | FK `staff_assignment.id` |
| `occurred_at` | 발생 시각 | `DATETIME(6)` | 불가 | — | — |
| `actor_type` | 작업자 유형 | `VARCHAR(32)` | 불가 | — | 작업자 유형 |
| `actor_owner_id` | 작업 점주 | `BIGINT` | 허용 | — | FK `owner_identity.id` |
| `actor_staff_id` | 작업 점원 | `BIGINT` | 허용 | — | FK `staff.id` |
| `previous_permissions` | 변경 전 배정·권한 | `JSON` | 허용 | — | — |
| `current_permissions` | 변경 후 배정·권한 | `JSON` | 불가 | — | — |

권한 JSON은 `assignmentActive`, `canViewDashboard`, `canCorrectReceipt` 불리언을 저장한다. 이전 배정이 없는 생성 건의 `previous_permissions`는 `NULL`이다.

### `store_onboarding_step` · 첫 설정 단계

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `store_id` | 점포 | `BIGINT` | 불가 | — | FK `store.id` |
| `step_code` | 단계 코드 | `VARCHAR(32)` | 불가 | — | — |
| `completed_at` | 완료 시각 | `DATETIME(6)` | 허용 | — | — |
| `created_at` | 생성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |

`UNIQUE (store_id, step_code)`.

### `store_usage_day` · 일별 소비 입력 마감

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `store_id` | 점포 | `BIGINT` | 불가 | — | FK `store.id` |
| `business_date` | 한국 업무일 | `DATE` | 불가 | — | — |
| `closed_at` | 마감 시각 | `DATETIME(6)` | 허용 | — | 미마감 상태는 `NULL` |
| `created_at` | 생성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |

`UNIQUE (store_id, business_date)`. 마감 해제는 `closed_at`을 `NULL`로 변경한다. 동일 상태를 다시 저장하면 시각을 보존한다.

### `item` · 품목

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `store_id` | 점포 | `BIGINT` | 불가 | — | FK `store.id` |
| `name` | 이름 | `VARCHAR(150)` | 불가 | — | — |
| `active_name` | 활성 품목명 | `VARCHAR(150)` | 허용 | — | 생성 컬럼 |
| `base_unit` | 기준 단위 | `VARCHAR(32)` | 불가 | — | — |
| `item_kind` | 품목 유형 | `VARCHAR(32)` | 불가 | — | — |
| `default_sale_unit_price` | 기본 판매 단가 | `BIGINT` | 허용 | — | `≥ 0` |
| `deleted_at` | 삭제 시각 | `DATETIME(6)` | 허용 | — | — |
| `shortage_threshold` | 재고 부족 기준 | `BIGINT` | 허용 | — | `≥ 0` |
| `overstock_threshold` | 재고 과잉 기준 | `BIGINT` | 허용 | — | `≥ 0` |
| `created_at` | 생성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |

`UNIQUE (store_id, active_name)`. `active_name`은 활성 행일 때 `TRIM(name)`, 삭제 행일 때 `NULL`을 생성한다. 두 기준을 지정하면 부족 기준 ≤ 과잉 기준이다. 생성 컬럼과 고유 제약은 배포 SQL에 포함한다.

### `supplier` · 거래처

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `owner_id` | 소유 점주 | `BIGINT` | 불가 | — | FK `owner_identity.id` |
| `name` | 이름 | `VARCHAR(150)` | 불가 | — | — |
| `contact` | 연락처 | `VARCHAR(255)` | 허용 | — | — |
| `deleted_at` | 삭제 시각 | `DATETIME(6)` | 허용 | — | — |
| `created_at` | 생성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |

### `purchase_order` · 발주

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `store_id` | 점포 | `BIGINT` | 불가 | — | FK `store.id` |
| `supplier_id` | 거래처 | `BIGINT` | 불가 | — | FK `supplier.id` |
| `ordered_on` | 발주일 | `DATE` | 불가 | — | — |
| `deleted_at` | 삭제 시각 | `DATETIME(6)` | 허용 | — | — |
| `created_at` | 생성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |

발주와 거래처의 점주가 같아야 한다. 논리 삭제 시 상세를 보존한다.

### `purchase_order_line` · 발주 상세

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `purchase_order_id` | 발주 | `BIGINT` | 불가 | — | FK `purchase_order.id` |
| `item_id` | 품목 | `BIGINT` | 불가 | — | FK `item.id` |
| `quantity` | 수량 | `BIGINT` | 불가 | — | `> 0` |
| `base_unit` | 발주 수량 단위 | `VARCHAR(32)` | 허용 | — | `EA`, `G`, `ML` |

`UNIQUE (purchase_order_id, item_id)`. 품목은 헤더와 같은 점포에 속해야 한다.

기존 상세는 저장 당시 단위를 확인할 수 있는 행만 채우고, 나머지는 `NULL`로 유지한다.

### `stock_receipt` · 실입고

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `store_id` | 점포 | `BIGINT` | 불가 | — | FK `store.id` |
| `received_at` | 실입고 시각 | `DATETIME(6)` | 불가 | — | — |
| `actor_type` | 작업자 유형 | `VARCHAR(32)` | 불가 | — | 작업자 유형 |
| `actor_owner_id` | 작업 점주 | `BIGINT` | 허용 | — | FK `owner_identity.id` |
| `actor_staff_id` | 작업 점원 | `BIGINT` | 허용 | — | FK `staff.id` |

실입고 한 건마다 헤더 한 행을 생성한다.

### `stock_receipt_request` · 실입고 요청

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `store_id` | 점포 ID | `BIGINT` | 불가 | — | — |
| `actor_type` | 작업자 역할 | `VARCHAR(32)` | 불가 | — | — |
| `actor_account_id` | 작업자 계정 ID | `BIGINT` | 불가 | — | — |
| `request_key` | 요청 키 | `VARCHAR(36)` | 불가 | — | — |
| `request_hash` | 본문 비교값 | `BINARY(32)` | 불가 | — | SHA-256 |
| `receipt_id` | 실입고 ID | `BIGINT` | 허용 | — | `UNIQUE` · FK `stock_receipt.id` |
| `response_body` | 최초 성공 데이터 | `JSON` | 허용 | — | — |

`PRIMARY KEY (store_id, actor_type, actor_account_id, request_key)`. 요청 기록과 최초 성공 데이터는 입고·재고 반영과 같은 트랜잭션에서 확정한다. 재요청 동작은 [실입고 등록 API](api-design.md#post-api-stores-storeid-receipts)를 따른다.

### `stock_deduction_request` · 판매·출고 요청

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `store_id` | 점포 ID | `BIGINT` | 불가 | — | — |
| `actor_type` | 작업자 역할 | `VARCHAR(32)` | 불가 | — | — |
| `actor_account_id` | 작업자 계정 ID | `BIGINT` | 불가 | — | — |
| `api_type` | 등록 API | `VARCHAR(16)` | 불가 | — | `SALES`, `ISSUES` |
| `request_key` | 요청 키 | `VARCHAR(36)` | 불가 | — | — |
| `request_hash` | 본문 비교값 | `BINARY(32)` | 불가 | — | 기본값 적용 후 SHA-256 |
| `movement_id` | 재고 변동 ID | `BIGINT` | 허용 | — | `UNIQUE` · FK `stock_movement.id` |
| `response_body` | 최초 성공 데이터 | `JSON` | 허용 | — | — |

`PRIMARY KEY (store_id, actor_type, actor_account_id, api_type, request_key)`. 요청 기록과 최초 성공 데이터는 재고 차감·변동 이력과 같은 트랜잭션에서 확정한다. 실패 시 함께 롤백한다. 기존 `stock_receipt_request`의 키·비교값·응답은 그대로 보존한다.

### `stock_receipt_line` · 실입고 상세

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `stock_receipt_id` | 실입고 | `BIGINT` | 불가 | — | FK `stock_receipt.id` |
| `item_id` | 품목 | `BIGINT` | 불가 | — | FK `item.id` |
| `quantity` | 수량 | `BIGINT` | 불가 | — | `> 0` |

`UNIQUE (stock_receipt_id, item_id)`. 품목은 헤더와 같은 점포에 속해야 한다. [발주 추천](business-rules.md#카페-발주량-산정)에서는 점포·품목별로 서로 다른 `stock_receipt_id`를 센다. 해당 상세의 원본 `RECEIPT` 변동을 `revises_movement_id`로 참조하는 `CANCELLATION`이 있으면 제외한다. `CORRECTION`은 횟수를 바꾸지 않는다.

### `stock_balance` · 현재고

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `store_id` | 점포 | `BIGINT` | 불가 | — | FK `store.id` |
| `item_id` | 품목 | `BIGINT` | 불가 | — | FK `item.id` |
| `quantity` | 수량 | `BIGINT` | 불가 | `0` | `≥ 0` |
| `version` | 현재 재고 버전 | `BIGINT` | 불가 | `0` | `≥ 0` |
| `created_at` | 생성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |

`UNIQUE (store_id, item_id)`. 품목 등록과 함께 생성한다. 현재고와 변동 이력은 같은 트랜잭션에서 갱신한다.

### `stocktake` · 실사

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `stock_balance_id` | 현재고 | `BIGINT` | 불가 | — | FK `stock_balance.id` |
| `counted_quantity` | 실물 확인 수량 | `BIGINT` | 불가 | — | `≥ 0` |
| `expected_version` | 실사 시작 버전 | `BIGINT` | 불가 | — | `≥ 0` |
| `counted_at` | 실사 시각 | `DATETIME(6)` | 불가 | — | — |
| `actor_type` | 작업자 유형 | `VARCHAR(32)` | 불가 | — | 작업자 유형 |
| `actor_owner_id` | 작업 점주 | `BIGINT` | 허용 | — | FK `owner_identity.id` |
| `actor_staff_id` | 작업 점원 | `BIGINT` | 허용 | — | FK `staff.id` |

`expected_version`이 현재 버전과 일치할 때 실사와 재고 변동을 함께 반영한다.

### `stock_movement` · 재고 변동

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `stock_balance_id` | 현재고 | `BIGINT` | 불가 | — | FK `stock_balance.id` |
| `balance_version` | 반영 직후 버전 | `BIGINT` | 불가 | — | `> 0` |
| `movement_type` | 변동 유형 | `VARCHAR(32)` | 불가 | — | — |
| `quantity_before` | 변동 전 수량 | `BIGINT` | 불가 | — | `≥ 0` |
| `quantity_delta` | 수량 증감 | `BIGINT` | 불가 | — | — |
| `quantity_after` | 변동 후 수량 | `BIGINT` | 불가 | — | `≥ 0` |
| `business_date` | 업무일 | `DATE` | 불가 | — | — |
| `occurred_at` | 발생 시각 | `DATETIME(6)` | 불가 | — | — |
| `actor_type` | 작업자 유형 | `VARCHAR(32)` | 불가 | — | 작업자 유형 |
| `actor_owner_id` | 작업 점주 | `BIGINT` | 허용 | — | FK `owner_identity.id` |
| `actor_staff_id` | 작업 점원 | `BIGINT` | 허용 | — | FK `staff.id` |
| `receipt_line_id` | 실입고 상세 | `BIGINT` | 허용 | — | FK `stock_receipt_line.id` |
| `stocktake_id` | 실사 | `BIGINT` | 허용 | — | FK `stocktake.id` |
| `revises_movement_id` | 정정 대상 변동 | `BIGINT` | 허용 | — | FK `stock_movement.id` |
| `reason` | 정정·취소 사유 | `VARCHAR(255)` | 허용 | — | — |
| `sale_unit_price_snapshot` | 당시 제안 단가 | `BIGINT` | 허용 | — | `≥ 0` |
| `sales_amount_delta` | 매출 증감액 | `BIGINT` | 허용 | — | — |

`UNIQUE (stock_balance_id, balance_version)`. 변동 후 수량 = 변동 전 수량 + 수량 증감이다. `INITIAL_STOCK`은 재고 행을 잠근 상태에서 기존 변동이 없을 때만 기록하며 수량 0도 이력으로 남긴다. 정정·취소에는 원본 변동 참조와 사유가 필수다. 판매 최초 행과 판매 조정 행에는 원 단위 매출 증감액을 기록한다.

### `item_reorder_setting` · 품목 추천 설정

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `item_id` | 품목 | `BIGINT` | 불가 | — | FK `item.id` · UQ |
| `lookback_days` | 참조 일수 | `SMALLINT` | 불가 | — | `> 0` |
| `coverage_days` | 발주 커버 일수 | `SMALLINT` | 불가 | — | `> 0` |
| `lead_time_days` | 납품 소요 일수 | `SMALLINT` | 허용 | — | `≥ 0` |
| `shelf_life_days` | 유통기한 일수 | `SMALLINT` | 허용 | — | `> 0` |
| `forecast_basis` | 소모량 산정 기준 | `VARCHAR(32)` | 불가 | — | — |
| `safety_stock_basis` | 안전재고 산정 기준 | `VARCHAR(32)` | 불가 | — | — |
| `safety_stock_rate` | 안전재고 비율 | `DECIMAL(7,4)` | 불가 | — | `0~1` |
| `minimum_order_quantity` | 최소 발주 수량 | `BIGINT` | 불가 | — | `> 0` |
| `order_multiple` | 발주 단위 | `BIGINT` | 불가 | — | `> 0` |
| `created_at` | 생성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |

납품 소요량 기준의 안전재고에는 `lead_time_days`가 필수다.

### `store_season` · 점포 시즌

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `store_id` | 점포 | `BIGINT` | 불가 | — | FK `store.id` |
| `name` | 이름 | `VARCHAR(50)` | 불가 | — | — |
| `start_month` | 시즌 시작 월 | `SMALLINT` | 불가 | — | 1~12 |
| `start_day` | 시즌 시작 일 | `SMALLINT` | 불가 | — | 1~31 |
| `end_month` | 시즌 종료 월 | `SMALLINT` | 불가 | — | 1~12 |
| `end_day` | 시즌 종료 일 | `SMALLINT` | 불가 | — | 1~31 |
| `created_at` | 생성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |

유효한 월·일을 사용하고 점포의 시즌 구간 간 중복을 거절한다. 연말을 넘길 수 있다.

### `recommendation_snapshot` · 추천 이력

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `item_id` | 품목 | `BIGINT` | 불가 | — | FK `item.id` |
| `calculated_at` | 산정 시각 | `DATETIME(6)` | 불가 | — | — |
| `expected_receipt_on` | 예정 입고일 | `DATE` | 불가 | — | — |
| `target_month` | 추천 대상 월 | `DATE` | 불가 | — | 대상 월 1일 |
| `recommended_quantity` | 권장 추가 발주량 | `BIGINT` | 불가 | — | `≥ 0` |
| `source_type` | 산정 출처 유형 | `VARCHAR(32)` | 불가 | — | — |
| `calculation_input` | 산정에 사용한 입력 | `JSON` | 불가 | — | — |
| `result_details` | 산정 결과 상세 | `JSON` | 불가 | — | — |
| `ai_explanation` | AI 설명 | `TEXT` | 허용 | — | — |

산정 수량이 있는 결과만 저장한다. 입력 JSON에는 `unit`과 [추천 API 계산 근거 필드](api-design.md#post-api-stores-storeid-recommendations)를 보존한다. 결과 JSON에는 `dayTypeDemands`, `warnings`, `explanation`을 저장한다. AI 설명만 이후에 채울 수 있다.

### `turnover_setting` · 회전율 설정

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `item_id` | 품목 | `BIGINT` | 불가 | — | FK `item.id` · UQ |
| `template_code` | 수식 템플릿 | `VARCHAR(32)` | 불가 | — | — |
| `custom_formula` | 사용자 수식 | `VARCHAR(500)` | 허용 | — | 사용자 수식 |
| `created_at` | 생성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |

`CUSTOM`을 선택할 때 `custom_formula`를 저장한다. 허용 지표와 연산은 [회전율 규칙](business-rules.md#재고-회전율)을 따른다.

### `area_usage_reference` · 상권 비교 데이터

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `area_code` | 상권 지역 코드 | `VARCHAR(64)` | 불가 | — | — |
| `sales_band` | 매출 구간 코드 | `VARCHAR(32)` | 불가 | — | — |
| `size_band` | 매장 규모 구간 코드 | `VARCHAR(32)` | 불가 | — | — |
| `item_key` | 비교 품목 키 | `VARCHAR(150)` | 불가 | — | — |
| `base_unit` | 기준 단위 | `VARCHAR(32)` | 불가 | — | — |
| `period_start` | 참조 시작일 | `DATE` | 불가 | — | — |
| `period_end` | 참조 종료일 | `DATE` | 불가 | — | — |
| `average_daily_usage` | 일평균 소모량 | `DECIMAL(19,4)` | 불가 | — | `≥ 0` |
| `source_key` | 원본 출처 키 | `VARCHAR(150)` | 불가 | — | — |
| `is_synthetic` | 가상 데이터 여부 | `BOOLEAN` | 불가 | — | — |

`UNIQUE (area_code, sales_band, size_band, item_key, base_unit, period_start, period_end, source_key)`. 참조 시작일은 종료일 이하여야 한다.

### `payment_provider_code` · 결제사 코드

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `code` | 결제사 코드 | `VARCHAR(32)` | 불가 | — | PK · `COLLATE utf8mb4_0900_ai_ci` · CHECK (`KAKAOPAY`, `TOSS_PAY`, 이력 전용 `TOSS_PAYMENTS`) |

### `payment` · 결제

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `owner_id` | 소유 점주 | `BIGINT` | 불가 | — | FK `owner_identity.id` |
| `provider_code` | 결제사 코드 | `VARCHAR(32)` | 불가 | — | FK `payment_provider_code.code` |
| `request_key` | StockFlow 결제 준비 멱등 키 | `VARCHAR(100)` | 불가 | — | — |
| `merchant_order_id` | PortOne 결제 식별자 | `VARCHAR(64)` | 불가 | — | UQ · PortOne `paymentId` |
| `provider_payment_id` | PortOne 거래 식별자 | `VARCHAR(200)` | 허용 | — | PortOne 응답의 `transactionId` · `COLLATE utf8mb4_0900_bin` |
| `amount` | 금액 | `BIGINT` | 불가 | — | `> 0` |
| `status` | 처리 상태 | `VARCHAR(32)` | 불가 | — | — |
| `failure_code` | 실패 코드 | `VARCHAR(32)` | 허용 | — | — |
| `requested_at` | 요청 시각 | `DATETIME(6)` | 불가 | — | — |
| `approved_at` | 승인 시각 | `DATETIME(6)` | 허용 | — | — |

`merchant_order_id`는 기존 컬럼명을 유지하고 PortOne 결제 준비 시 백엔드가 생성한 `paymentId`를 저장한다. 이 값은 PortOne 결제 조회 및 취소 API에 사용한다. StockFlow 내부 결제 식별자는 `id`다.

기존 직접 연동 거래의 주문번호를 PortOne 결제 ID로 확인 없이 사용하지 않는다.

`provider_payment_id`에는 PortOne 응답의 거래 식별자 `transactionId`가 제공되는 경우 저장한다. 이는 외부 거래 추적용이며 PortOne 결제 조회·취소의 기준 식별자는 `merchant_order_id`다.

`checkout_redirect_url`은 데스크톱 PortOne SDK 흐름에서 사용하지 않으므로 제거한다. 결제창 호출 정보는 결제 준비 응답에서 구성한다.

`UNIQUE (owner_id, request_key)`, `UNIQUE (merchant_order_id)`, `UNIQUE (provider_code, provider_payment_id)`. `FAILED`에는 실패 코드가 필요하다. 같은 준비 키의 재요청에는 저장된 결제 정보와 동일한 `merchant_order_id`를 반환한다.

### `entitlement` · 이용권

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `owner_id` | 소유 점주 | `BIGINT` | 불가 | — | FK `owner_identity.id` |
| `payment_id` | 결제 | `BIGINT` | 불가 | — | FK `payment.id` · UQ |
| `acquired_at` | 이용권 획득 시각 | `DATETIME(6)` | 불가 | — | — |
| `starts_at` | 이용 시작 시각 | `DATETIME(6)` | 불가 | — | — |
| `expires_at` | 만료 시각 | `DATETIME(6)` | 불가 | — | — |

시작 시각 < 만료 시각이다. 이용권과 결제의 점주가 같아야 한다. 현재 유효 여부는 시간 구간과 성공한 환불로 산출한다.

### `refund` · 환불

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `payment_id` | 결제 | `BIGINT` | 불가 | — | FK `payment.id` |
| `request_key` | StockFlow 환불 요청 멱등 키 | `VARCHAR(100)` | 불가 | — | — |
| `portone_idempotency_key` | PortOne 취소 멱등 키 | `VARCHAR(100)` | 불가 | — | UQ · 새 PortOne 요청은 UUID, 변환된 종료 이력은 `legacy-refund:<id>` |
| `provider_refund_id` | PortOne 취소 식별자 | `VARCHAR(128)` | 허용 | — | PortOne 취소 응답의 취소 식별자 |
| `amount` | 금액 | `BIGINT` | 불가 | — | `> 0` · 결제 전액 |
| `status` | 처리 상태 | `VARCHAR(32)` | 불가 | — | — |
| `requested_at` | 요청 시각 | `DATETIME(6)` | 불가 | — | — |
| `resolved_at` | 결과 확정 시각 | `DATETIME(6)` | 허용 | — | — |

`request_key`는 StockFlow 환불 시도, `portone_idempotency_key`는 PortOne 요청을 식별한다. 변환된 이력의 키는 PortOne에 전송하지 않는다. 결과 미확정과 확정 실패 후 재시도는 [환불 API](api-design.md#post-api-payments-paymentid-refunds)를 따른다.

`provider_refund_id`에는 PortOne 취소 응답에서 식별자가 제공되는 경우 이를 저장한다. `UNIQUE (payment_id, request_key)`, `UNIQUE (portone_idempotency_key)`. 같은 결제의 처리 중이거나 성공한 환불은 최대 한 건이다.

#### 결제 처리 트랜잭션

| 시점 | 저장과 동시성 규칙 |
|---|---|
| 결제 준비 | 한 트랜잭션에서 점주 → 기존 결제 순서로 필요한 행을 잠근다. 동일 `request_key`와 동일 결제 수단이면 기존 결제를 반환하고, 다른 수단이면 `CONFLICT`다. 신규 준비는 점주의 두 처리 중 참조가 모두 비어 있을 때만 허용한다. 결제 상태를 `PENDING`으로 저장하고 `owner.pending_payment_id`를 기록한 후 커밋한다. |
| PortOne 결제창 | 프런트엔드는 커밋 이후 PortOne SDK 결제창을 호출한다. 외부 결제가 `/approve`보다 먼저 성공할 수 있으므로, 응답 누락이나 브라우저 종료만으로 준비 기록을 폐기하지 않는다. |
| 결제 확인 전 | `approve`, `checkout-cancellation`, `checkout-failure`는 소유권과 결제 상태 및 처리 중 참조를 확인한다. 확정된 결제는 저장된 결과를 반환한다. 다른 결제 또는 환불이 처리 중이면 `BILLING_OPERATION_IN_PROGRESS`다. |
| 외부 결제 결과 조회 | DB 트랜잭션과 행 잠금을 해제한 상태에서 저장된 `merchant_order_id`로 PortOne 결제를 조회한다. 준비한 결제 ID, 수단 또는 채널, 통화, 금액 및 외부 상태를 확인한다. |
| 결제 결과 확정 | 다시 점주 → 결제 순서로 잠그고 처리 중 참조와 현재 상태를 확인한다. 유효한 `PAID`이면 `APPROVED`와 이용권 지급을 한 트랜잭션에서 저장한다. 취소·실패가 확정되면 `FAILED`와 실패 코드를 저장한다. 두 경우 모두 확정 결과 저장과 `pending_payment_id` 해제를 같은 트랜잭션에서 처리한다. 이미 확정된 결제에는 이용권을 중복 지급하지 않는다. |
| 결제 결과 미확정 | 통신 오류, 브라우저 이탈 또는 외부 결제의 최종 상태가 불명확하면 `PENDING`과 `pending_payment_id`를 유지한다. 재접속 시 기존 결제를 확인하고 동일 결제 ID로 승인 확인을 재요청할 수 있다. 신규 결제 준비나 환불은 기존 건이 확정될 때까지 제한한다. |
| 환불 요청 전 | 점주 → 결제 → 기존 환불 순서로 필요한 행을 잠근다. 동일 요청 키의 확정 결과는 그대로 반환한다. 미확정 요청은 기존 환불을 재확인한다. 신규 환불은 다른 처리 중 참조가 없고 최신 이용권과 24시간 조건을 충족한 경우에만 생성한다. `PENDING` 환불과 PortOne 멱등 키, `pending_refund_id`를 저장한 뒤 커밋한다. |
| 외부 환불 호출·재확인 | DB 행 잠금을 해제한 상태에서 신규 시도는 PortOne 취소 API를 호출한다. 같은 요청 키로 미확정 시도를 재확인할 때는 기존 결제와 취소 내역을 조회하며 새로운 취소 요청을 시작하지 않는다. |
| 환불 결과 확정 | 동일한 잠금 순서로 다시 상태를 확인한다. 전액 취소 성공이면 `SUCCEEDED`와 이용권 기간 원복을, 확정 실패이면 `FAILED`와 기존 이용권 유지를 반영한다. 확정 결과 저장과 `pending_refund_id` 해제를 같은 트랜잭션에서 처리한다. |
| 환불 결과 미확정 | 환불의 `PENDING`과 `pending_refund_id`를 유지하고 이용권 기간을 변경하지 않는다. 같은 환불 요청 키로 결과를 재확인한다. |

### `notification` · 알림

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `owner_id` | 소유 점주 | `BIGINT` | 불가 | — | FK `owner_identity.id` |
| `store_id` | 점포 | `BIGINT` | 허용 | — | FK `store.id` |
| `item_id` | 품목 | `BIGINT` | 허용 | — | FK `item.id` |
| `type_code` | 알림 유형 | `VARCHAR(32)` | 불가 | — | — |
| `event_key` | 알림 발생 키 | `VARCHAR(191)` | 불가 | — | — |
| `notified_at` | 알림 발생 시각 | `DATETIME(6)` | 불가 | — | — |
| `header_visible` | 헤더 표시 여부 | `BOOLEAN` | 불가 | — | — |
| `read_at` | 읽은 시각 | `DATETIME(6)` | 허용 | — | — |

`UNIQUE (owner_id, event_key)`. 재고 알림은 점포·품목·상태·업무일, 이용권 알림은 최종 만료 시각·사전 일수로 발생 키를 구성한다.

<a id="email-delivery"></a>

### `email_delivery` · 이메일 발송

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `notification_id` | 알림 | `BIGINT` | 불가 | — | FK `notification.id` · UQ |
| `status` | 처리 상태 | `VARCHAR(32)` | 불가 | — | — |
| `attempt_count` | 발송 시도 횟수 | `INT` | 불가 | `0` | `≥ 0` |
| `last_attempt_at` | 최종 발송 시도 시각 | `DATETIME(6)` | 허용 | — | — |
| `sent_at` | 발송 성공 시각 | `DATETIME(6)` | 허용 | — | — |
| `stock_item_name` | 알림 생성 시 품목명 | `VARCHAR(150)` | 허용 | — | — |
| `stock_quantity` | 알림 생성 시 현재고 | `BIGINT` | 허용 | — | `≥ 0` |
| `stock_threshold` | 알림 생성 시 해당 유형의 기준 수량 | `BIGINT` | 허용 | — | `≥ 0` |
| `stock_base_unit` | 알림 생성 시 기준 단위 | `VARCHAR(32)` | 허용 | — | CHECK · 대문자 `EA`, `G`, `ML` |

발송은 `PENDING`이고 시도 횟수가 0인 행에서 한 번만 선점한다. SMTP 호출 전 준비에 실패하면 `FAILED`, SMTP 접수를 확인하면 `SENT`로 기록한다. 접수 여부가 불명확하거나 선점 후 처리가 중단되면 `PENDING`과 시도 이력을 보존한다. [발송 상태 점검](deployment/db-schema-operations.md#email-delivery-review)

신규 재고 메일의 네 재고 필드는 필수다. 즉시·일일 알림 모두 판정에 사용한 값을 알림 및 발송 행과 같은 트랜잭션에서 저장한다. 이용권 메일과 기존 발송 행의 네 필드는 모두 `NULL`이다. 기존 발송 대기 건에 저장값이 없으면 재고 상세 패널을 생략하고 기존 점포·계정 정보를 발송한다.

시연·운영 DB의 적용 순서는 [배포 DB 스키마 운영](deployment/db-schema-operations.md#stock-mail-schema)을 따른다.

<a id="owner-post"></a>

### `owner_post` · 점주 게시글

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `owner_id` | 작성자 | `BIGINT` | 불가 | — | FK `owner_identity.id` |
| `category` | 말머리 | `VARCHAR(32)` | 불가 | — | CHECK · [말머리 코드](#owner-post-category) |
| `title` | 제목 | `VARCHAR(100)` | 불가 | — | — |
| `content` | 본문 | `VARCHAR(5000)` | 불가 | — | — |
| `created_at` | 작성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |
| `deleted_at` | 삭제 시각 | `DATETIME(6)` | 허용 | — | — |

### `owner_post_comment` · 점주 게시판 댓글

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `owner_post_id` | 게시글 | `BIGINT` | 불가 | — | FK `owner_post.id` |
| `owner_id` | 작성자 | `BIGINT` | 불가 | — | FK `owner_identity.id` |
| `content` | 댓글 내용 | `VARCHAR(500)` | 불가 | — | — |
| `created_at` | 작성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |
| `deleted_at` | 삭제 시각 | `DATETIME(6)` | 허용 | — | — |

<a id="handover-post"></a>

### `handover_post` · 점포 인수인계 글

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `store_id` | 소속 점포 | `BIGINT` | 불가 | — | FK `store.id` |
| `author_owner_id` | 작성 점주 | `BIGINT` | 허용 | — | FK `owner_identity.id` |
| `author_staff_id` | 작성 점원 | `BIGINT` | 허용 | — | FK `staff.id` |
| `category` | 말머리 | `VARCHAR(32)` | 불가 | — | CHECK · [인수인계 코드](#handover-post-category) |
| `title` | 제목 | `VARCHAR(100)` | 불가 | — | — |
| `content` | 본문 | `VARCHAR(5000)` | 불가 | — | — |
| `created_at` | 작성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |
| `deleted_at` | 삭제 시각 | `DATETIME(6)` | 허용 | — | — |
| `deleted_by_owner_id` | 삭제한 점주 | `BIGINT` | 허용 | — | FK `owner_identity.id` |

### `handover_post_comment` · 점포 인수인계 댓글

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `handover_post_id` | 인수인계 글 | `BIGINT` | 불가 | — | FK `handover_post.id` |
| `author_owner_id` | 작성 점주 | `BIGINT` | 허용 | — | FK `owner_identity.id` |
| `author_staff_id` | 작성 점원 | `BIGINT` | 허용 | — | FK `staff.id` |
| `content` | 댓글 내용 | `VARCHAR(500)` | 불가 | — | — |
| `created_at` | 작성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |
| `deleted_at` | 삭제 시각 | `DATETIME(6)` | 허용 | — | — |
| `deleted_by_owner_id` | 삭제한 점주 | `BIGINT` | 허용 | — | FK `owner_identity.id` |

인수인계 두 테이블에 `CHECK ((author_owner_id IS NULL) <> (author_staff_id IS NULL))`를 적용한다. 두 테이블에 `CHECK (deleted_by_owner_id IS NULL OR deleted_at IS NOT NULL)`를 적용해 삭제 실행자가 기록된 행에 삭제 시각을 요구한다. 등록 시 글의 소속 점포와 작성자의 소유·배정을 대조한다. 댓글의 점포는 부모 글로 판별하며 점원 계정 삭제 후에도 작성자 FK를 유지한다.

<a id="board-logical-deletion"></a>

### 두 게시판의 논리 삭제

글·댓글은 원문을 보존하고 `deleted_at`으로 논리 삭제한다. 글 수정·삭제와 댓글 등록·수정·삭제 시 먼저 글을 잠그고 `deleted_at IS NULL`을 확인한다. 글 삭제 시 같은 트랜잭션에서 미삭제 댓글에도 같은 삭제 시각을 기록한다.

인수인계에서 점주가 삭제하면 삭제 대상과 함께 삭제되는 미삭제 댓글에 `deleted_by_owner_id`를 기록한다. 기존 삭제 행, 미삭제 행, 점원이 삭제한 행의 이 값은 NULL이다. 이미 삭제된 댓글의 삭제 시각과 실행자는 덮어쓰지 않는다.

<a id="상태-코드"></a>

## 상태 코드

| 구분 | 저장 코드 |
|---|---|
| 기준 단위 | `EA`, `G`, `ML` |
| 날짜 유형 | `WEEKDAY`, `WEEKEND`, `PUBLIC_HOLIDAY` |
| 결제 상태 | `PENDING`, `APPROVED`, `FAILED` |
| 결제사 | `payment.provider_code` 정의 참조 |
| 점주 가입 방식 | `EMAIL`, `NAVER`, `GOOGLE` |
| 소셜 로그인 제공자 | `NAVER`, `GOOGLE` |
| 환불 상태 | `PENDING`은 결과 확인 전 중복 요청을 제어하는 내부 상태다. 확정 결과는 `SUCCEEDED`, `FAILED`다. |
| 결제 실패 코드 | `PAYMENT_DECLINED`, `PAYMENT_CANCELLED` |
| 이메일 상태 | `PENDING`, `SENT`, `FAILED` |

| 컬럼 | 도메인 코드 |
|---|---|
| `item.item_kind` | `RETAIL`, `INGREDIENT` |
| `stock_movement.movement_type` | `INITIAL_STOCK`, `RECEIPT`, `SALE`, `CONSUMPTION_ISSUE`, `OTHER_ISSUE`, `STOCKTAKE_ADJUSTMENT`, `CORRECTION`, `CANCELLATION` |
| `item_reorder_setting.forecast_basis` | `DAILY_AVERAGE`, `MONTHLY_AVERAGE` |
| `item_reorder_setting.safety_stock_basis` | `DAILY_CONSUMPTION_PERCENT`, `LEAD_TIME_CONSUMPTION_PERCENT` |
| `recommendation_snapshot.source_type` | `STORE_HISTORY`, `AREA_REFERENCE` |
| `turnover_setting.template_code` | `NET_SALES`, `CONSUMPTION_ISSUES`, `CUSTOM` |
| `notification.type_code` | `STOCK_SHORTAGE`, `STOCK_EXCESS`, `ENTITLEMENT_EXPIRY` |
| `store_onboarding_step.step_code` | `STORE_REGISTRATION`, `ITEM_SETUP`, `INITIAL_STOCK`, `REORDER_SETTINGS`, `ALERT_SETTINGS` |
| <a id="owner-post-category"></a>`owner_post.category` | `QUESTION` 질문, `INFO` 정보 공유, `FREE` 자유 |
| <a id="handover-post-category"></a>`handover_post.category` | `GENERAL` 일반, `INVENTORY` 재고, `FACILITY` 시설, `CUSTOMER_SERVICE` 고객 응대 |

공통 enum은 [코드 컨벤션](convention.md)을 따른다. 저장 코드와 공개 API 값에는 순번을 사용하지 않는다.

## 우선 검증할 조회

| 조회 | 인덱스 |
|---|---|
| 재고 변경 이력 | `stock_movement(stock_balance_id, occurred_at, id)` · 버전 조회는 테이블의 복합 고유 키 사용 |
| 발주 목록 | `purchase_order(store_id, deleted_at, ordered_on, id)` |
| 읽지 않은 헤더 알림 | `notification(owner_id, header_visible, read_at, notified_at, id)` |
| 추천 이력 | `recommendation_snapshot(item_id, calculated_at, id)` |
| 품목별 실입고 횟수 | `stock_receipt_line(item_id, stock_receipt_id)` |
| 점주 이용권 기간 조회 | `entitlement(owner_id, starts_at, expires_at)` |

점주 게시판 인덱스 후보와 채택 기준은 [게시판 조회 성능 검증](qa/board-performance.md)을 따른다.
