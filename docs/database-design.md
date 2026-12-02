# 데이터베이스 설계서 및 ERD

## 도메인별 테이블 수

| 도메인 | 테이블 수 |
|---|---:|
| 계정·점포 | 8 |
| 품목·재고·발주 | 9 |
| 추천·분석 | 5 |
| 결제·이용권·알림 | 5 |
| **합계** | **27** |

## DB 환경과 스키마 관리

| 환경 | DBMS | Hibernate `ddl-auto` |
|---|---|---|
| 개인 개발·CI | Docker MySQL 8.4 | `validate` |
| 공용 개발 | Amazon RDS for MySQL 8.4 | `validate` |
| 시연 | 별도 Amazon RDS for MySQL 8.4 | `validate` |
| 운영 | 별도 Amazon RDS for MySQL 8.4 | `validate` |

- 공용 개발·시연·운영 DB와 접속 계정은 환경별로 분리한다. H2를 사용하지 않는다.
- Flyway는 도입하지 않는다. 모든 환경에서 동일한 스키마 정의 SQL을 사용하고 Hibernate는 엔티티와 DB 스키마의 호환성을 검증한다.
- Hibernate의 `create`, `create-drop`, `update`를 정규 스키마 생성 및 변경 수단으로 사용하지 않는다.
- MySQL 8.0의 기존 데이터나 스키마를 보존해 이전하는 경우, 8.4 호환성 사전 점검과 복제 환경의 접속·스키마·초기 데이터 검증을 먼저 수행한다.

### 스키마 SQL 관리

| 파일 | 목적 |
|---|---|
| `src/main/resources/db/schema.sql` | 신규 DB에 적용하는 최신 전체 스키마 |
| `src/main/resources/db/changes/*.sql` | 기존 DB에 순서대로 적용하는 스키마 변경 SQL |
| `src/main/resources/db/data.sql` | 개발·시연용 초기 데이터 |

- 전체 스키마 SQL에는 테이블, 컬럼, 기본값, 생성 컬럼, 제약조건, 인덱스 및 필요한 문자 비교 규칙을 포함한다.
- 스키마 변경 시 엔티티, 전체 스키마 SQL, 기존 DB 변경용 SQL과 DB 설계서를 함께 수정한다.
- 변경용 SQL의 파일명에는 적용 순서를 식별할 수 있는 일련번호와 변경 목적을 포함한다. 적용 완료된 변경용 SQL은 수정하지 않고 후속 변경용 SQL을 추가한다.
- 기존 DB에는 아직 적용하지 않은 변경용 SQL만 순서대로 실행하고, 적용한 파일과 결과를 기록한다.
- 개인 개발·CI에서 신규 DB를 준비할 때는 전체 스키마 SQL을 적용한다. 기존 데이터를 보존해야 하는 DB에는 변경용 SQL을 적용한다.
- 스키마 SQL과 초기 데이터 SQL은 애플리케이션 기동 시 자동으로 실행하지 않는다. DB 준비 또는 배포 과정에서 명시적으로 실행한다.
- 공용 개발·시연·운영 DB의 변경은 적용 전 영향 범위를 검토한다. 데이터 손실 가능성이 있는 변경은 백업과 복구 방법을 확인한 뒤 수행한다.

### DB 제약조건 적용과 검증

| 대상 | 적용 기준 |
|---|---|
| 생성 컬럼 | `owner.local_email`, `item.active_name`의 생성식을 SQL에 정의한다. |
| 고유 제약 | 단일 및 복합 UNIQUE 제약을 DB에 정의한다. |
| 외래키 | 참조 무결성을 보장하고 연쇄 삭제를 적용하지 않는다. |
| CHECK 제약 | 수량·금액의 범위, 컬럼 간 관계 등 같은 행에서 검증할 수 있는 업무 제약을 DB에 정의한다. |
| 문자 비교 | `owner_social_identity.provider_subject`, `payment.provider_payment_id` 등 대소문자 구분이 필요한 식별자의 비교 규칙을 명시한다. |
| 인덱스 | 테이블별 제약 및 우선 검증할 조회의 인덱스를 SQL에 정의한다. |

- 다른 테이블의 데이터나 여러 행의 상태를 함께 확인해야 하는 업무 규칙은 Service 계층의 검증과 트랜잭션으로 보장한다.
- Hibernate의 `validate` 결과만으로 생성식, CHECK, UNIQUE, 인덱스 및 문자 비교 규칙까지 검증되었다고 판단하지 않는다.
- `SHOW CREATE TABLE`, `SHOW INDEX` 및 MySQL 메타데이터 조회를 통해 실제 스키마와 설계 계약을 대조한다.
- 개인 개발·CI에서는 제약조건을 위반하는 데이터의 저장이 실제로 거절되는지 검증한다.
- 신규 DB에 전체 스키마 SQL을 적용한 결과와 기존 DB에 변경용 SQL을 적용한 결과가 동일한 스키마 계약을 충족해야 한다.

## DB 공통 정책

| 항목 | 기준 |
|---|---|
| 테이블·컬럼 | 테이블은 단수형 `snake_case`로 작성한다. 컬럼은 `snake_case`, 기본키는 `id`, 외래키는 `store_id`처럼 참조 대상을 나타내는 이름을 사용한다. |
| 키와 수량 타입 | 기본키·외래키는 `BIGINT`다. 현재고·입고·발주 수량은 품목 기준 단위의 정수로 저장한다. |
| 논리 삭제 | 품목·거래처·발주·점원 계정·점원 배정은 물리 삭제하지 않는다. 삭제된 항목은 활성 목록과 신규 선택에서 제외하고 기존 이력에서 참조할 수 있게 한다. 점원 계정·배정의 삭제는 다음 요청부터 접근 검사에 반영한다. |
| 이력 보존 | 재고 변경·결제·환불은 이력으로 보존한다. 정정·취소 시 과거 내역을 삭제하지 않고 변경분과 대상을 추적할 수 있게 한다. |
| 감사 정보 | 일반 관리 데이터에 생성·수정 일시를 저장한다. 재고 정정·실사·권한 변경에는 변경 일시와 작업자를 기록한다. |
| 시간 | 업무 시간대는 UTC+09:00으로 고정한다. 영업일·발주일은 `DATE`, 설정 시각은 `TIME`, 결제·알림·변경의 발생 시각은 UTC 값을 담은 `DATETIME(6)`으로 저장한다. 애플리케이션에서 UTC 변환을 적용하고 화면에는 UTC+09:00으로 표시한다. |

## Redis 인증 상태 관리

Redis는 로그인 상태, 갱신 토큰, 이메일 확인 및 일회성 소셜 인증 상태를 관리한다. 계정, 점포 배정, 기능 권한과 이용권의 원본은 MySQL이다.

### 로그인 세션

| 논리 필드 | 내용 |
|---|---|
| `accountId` | 계정 식별자 |
| `role` | OWNER 또는 STAFF |
| `createdAt` | 로그인 시각 |
| `lastActivityAt` | 마지막 사용자 활동 시각 |
| `absoluteExpiresAt` | 로그인 후 24시간의 절대 만료 시각 |
| `refreshTokenHash` | 갱신 토큰의 SHA-256 해시 |
| `refreshVersion` | 갱신 토큰 회전 버전 |
| `credentialVersion` | 점원 로그인 당시의 인증 정보 버전. 점주 로그인에서는 사용하지 않음 |

- 로그인 세션은 고유한 세션 식별자를 키로 사용하는 Redis Hash로 저장한다.
- 초기 TTL은 미활동 시간과 절대 만료까지 남은 시간 중 작은 값으로 설정한다.
- 토큰 회전은 갱신 토큰 해시와 회전 버전만 변경한다.
- 사용자 활동은 마지막 활동 시각과 TTL을 변경하되 절대 만료 시각을 초과하지 않는다.
- 생성과 최초 TTL 설정, 회전, 활동 갱신은 각각 원자적으로 처리한다.
- 로그인 세션이 삭제되거나 만료되었으면 갱신 또는 활동 처리에서 이를 다시 생성하지 않는다.

### 일회성 인증 상태

| 대상 | 유효 시간 |
|---|---|
| 이메일 확인 코드 | 5분 |
| 이메일 재발송 제한 | 60초 |
| 가입용 이메일 확인 토큰 | 10분 |
| OAuth 시작 상태 | 10분 |
| 이메일 누락 소셜 가입 상태 | 30분 |

- 이메일 확인 코드는 검증에 필요한 안전한 검증값과 실패 횟수 및 이메일 연결 정보를 보관한다.
- 확인 코드의 검증, 횟수 변경, 토큰 발급 및 토큰 소비는 경쟁 요청에서도 일회성 정책을 위반하지 않아야 한다.
- Redis 장애 시 인증 또는 이메일 확인을 우회하지 않는다.
- Redis 키의 물리명과 직렬화 형식은 공통 기반 구현에서 확정한다.
- Redis의 일회성 인증 상태는 MySQL 애플리케이션 테이블 수에 포함하지 않는다.

참고: [Redis + JWT 기술 검증 결과](technical-validation/redis-jwt.md).

## 개발·시연 초기 데이터

- 두 카페 매장, 서로 다른 권한의 점원, 실입고가 각각 9회·10회인 품목, 재고·이용권 알림과 테스트 결제·환불 사례를 포함한다.
- 신규 점주의 매장과 수년치 소비·재고 이력이 있는 점주의 매장을 번갈아 조회한다. 비교 가능한 상권 데이터가 있는 신규 매장은 상권 참고량을, 실입고 기준을 충족하고 소비 기록이 충분한 기존 매장은 매장 이력 기반 추천을 표시한다.
- AI 설명 생성 실패 시에도 추천 수량과 기본 계산 근거가 표시되는지 검증한다.
- 공용 개발·시연에서 스키마 준비 후 `src/main/resources/db/data.sql`을 명시적으로 실행한다. 애플리케이션 기동 시 자동 적재하지 않는다.
- 개발·시연용 초기 데이터는 운영 DB에 적재하지 않는다. 같은 환경에서 다시 적재해도 동일한 데이터가 중복 생성되지 않아야 한다.

## 핵심 ERD

```mermaid
erDiagram
    owner ||--o{ staff : creates
    owner ||--o| owner_social_identity : authenticates
    owner ||--o{ store : owns
    staff ||--|| staff_assignment : belongs_via
    store ||--o{ staff_assignment : has
    staff_assignment ||--o{ staff_assignment_event : logs
    store ||--o{ store_onboarding_step : configures
    store ||--o{ store_usage_day : closes
    store ||--o{ item : owns
    owner ||--o{ supplier : manages
    store ||--o{ purchase_order : records
    supplier ||--o{ purchase_order : supplies
    purchase_order ||--|{ purchase_order_line : contains
    item ||--o{ purchase_order_line : ordered_as
    store ||--o{ stock_receipt : records
    stock_receipt ||--|{ stock_receipt_line : contains
    item ||--o{ stock_receipt_line : received_as
    store ||--o{ stock_balance : maintains
    item ||--|| stock_balance : tracked_in
    stock_balance ||--o{ stock_movement : has
    stock_balance ||--o{ stocktake : counts
    item ||--o| item_reorder_setting : configures
    store ||--o{ store_season : defines
    item ||--o{ recommendation_snapshot : records
    item ||--o| turnover_setting : defines
    owner ||--o{ payment : makes
    payment ||--o| entitlement : grants
    payment ||--o{ refund : may_refund
    owner ||--o{ notification : receives
    store o|--o{ notification : concerns
    item o|--o{ notification : concerns
    notification ||--o| email_delivery : dispatches
```

## 컬럼과 제약

- `PK`는 기본키, `FK`는 외래키, `UQ`는 고유 제약이다. 외래키는 참조 대상을 연쇄 삭제하지 않는다.
- 시각 컬럼의 UTC 저장과 한국 업무 날짜는 [DB 공통 정책](#db-공통-정책)을 따른다. 기본값 `—`은 DB 기본값을 지정하지 않는다는 뜻이다.
- 작업자 유형은 `OWNER`, `STAFF`, `SYSTEM`이다. 점주·점원은 자기 유형의 FK만 채우며 시스템은 두 FK를 비운다.
- 테이블별 복합 제약은 각 표 아래에, 저장 enum은 [상태 코드](#상태-코드)에 정의한다.

### `owner` · 점주

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `email` | 이메일 | `VARCHAR(254)` | 불가 | — | — |
| `signup_method` | 가입 방식 | `VARCHAR(32)` | 불가 | — | — |
| `local_email` | 직접 가입 이메일 | `VARCHAR(254)` | 허용 | — | UQ · 생성 컬럼 |
| `password_hash` | 비밀번호 해시 | `VARCHAR(255)` | 허용 | — | — |
| `display_name` | 표시 이름 | `VARCHAR(100)` | 불가 | — | — |
| `created_at` | 생성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |

`local_email`은 직접 가입일 때 `LOWER(TRIM(email))`, 나머지는 `NULL`을 생성한다. `password_hash`는 직접 가입만 필수다.

### `owner_social_identity` · 점주 소셜 식별자

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `owner_id` | 소유 점주 | `BIGINT` | 불가 | — | FK `owner.id` · UQ |
| `provider_code` | 제공자 코드 | `VARCHAR(32)` | 불가 | — | — |
| `provider_subject` | 제공자 계정 식별자 | `VARCHAR(255)` | 불가 | — | 대소문자 구분 |
| `created_at` | 생성 시각 | `DATETIME(6)` | 불가 | — | — |

`UNIQUE (provider_code, provider_subject)`. `provider_code`는 점주의 `signup_method`와 같아야 한다.

### `staff` · 점원

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `owner_id` | 소유 점주 | `BIGINT` | 불가 | — | FK `owner.id` |
| `login_id` | 로그인 ID | `VARCHAR(64)` | 불가 | — | UQ |
| `password_hash` | 비밀번호 해시 | `VARCHAR(255)` | 불가 | — | — |
| `credential_version` | 인증 정보 버전 | `BIGINT` | 불가 | `0` | `≥ 0` |
| `display_name` | 표시 이름 | `VARCHAR(100)` | 불가 | — | — |
| `deleted_at` | 삭제 시각 | `DATETIME(6)` | 허용 | — | — |
| `created_at` | 생성 시각 | `DATETIME(6)` | 불가 | — | — |
| `updated_at` | 수정 시각 | `DATETIME(6)` | 불가 | — | — |

점원의 비밀번호 변경·재설정 시 비밀번호 해시 변경과 `credential_version` 증가를 같은 트랜잭션에서 반영한다. 로그인 시점의 인증 정보 버전을 Redis 로그인 세션에 저장하며 보호 API 인증과 토큰 갱신 시 최신 DB 값과 비교한다.

점원 계정이 삭제되었거나 인증 정보 버전이 일치하지 않으면 기존 로그인 상태를 사용할 수 없다. 점포 배정 및 개별 기능 권한의 변경에는 인증 정보 버전을 증가시키지 않는다.

### `store` · 점포

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `owner_id` | 소유 점주 | `BIGINT` | 불가 | — | FK `owner.id` |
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
| `actor_owner_id` | 작업 점주 | `BIGINT` | 허용 | — | FK `owner.id` |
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

`UNIQUE (store_id, active_name)`. `active_name`은 활성 행일 때 `TRIM(name)`, 삭제 행일 때 `NULL`을 생성한다. 두 기준을 지정하면 부족 기준 ≤ 과잉 기준이다. 생성 컬럼과 고유 제약은 모든 환경에 적용하는 스키마 SQL에 포함한다.

기준 단위와 품목 유형은 최초 재고 변동이 발생하기 전까지만 변경할 수 있다. `INITIAL_STOCK`을 포함한 재고 변동이 한 건이라도 있으면 기존 값을 유지해야 한다.

기준 단위·품목 유형 변경과 최초 재고 변동은 같은 현재고 행을 잠그는 방식으로 경쟁을 제어한다. 잠금을 획득한 뒤 최신 품목 정보와 재고 변동 존재 여부를 확인한다.

### `supplier` · 거래처

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `owner_id` | 소유 점주 | `BIGINT` | 불가 | — | FK `owner.id` |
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

`UNIQUE (purchase_order_id, item_id)`. 품목은 헤더와 같은 점포에 속해야 한다.

### `stock_receipt` · 실입고

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `store_id` | 점포 | `BIGINT` | 불가 | — | FK `store.id` |
| `received_at` | 실입고 시각 | `DATETIME(6)` | 불가 | — | — |
| `actor_type` | 작업자 유형 | `VARCHAR(32)` | 불가 | — | 작업자 유형 |
| `actor_owner_id` | 작업 점주 | `BIGINT` | 허용 | — | FK `owner.id` |
| `actor_staff_id` | 작업 점원 | `BIGINT` | 허용 | — | FK `staff.id` |

실입고 한 건마다 헤더 한 행을 생성한다.

### `stock_receipt_line` · 실입고 상세

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `stock_receipt_id` | 실입고 | `BIGINT` | 불가 | — | FK `stock_receipt.id` |
| `item_id` | 품목 | `BIGINT` | 불가 | — | FK `item.id` |
| `quantity` | 수량 | `BIGINT` | 불가 | — | `> 0` |

`UNIQUE (stock_receipt_id, item_id)`. 품목은 헤더와 같은 점포에 속해야 한다. 실입고 횟수는 품목별 원본 헤더 기준이다.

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
| `actor_owner_id` | 작업 점주 | `BIGINT` | 허용 | — | FK `owner.id` |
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
| `actor_owner_id` | 작업 점주 | `BIGINT` | 허용 | — | FK `owner.id` |
| `actor_staff_id` | 작업 점원 | `BIGINT` | 허용 | — | FK `staff.id` |
| `receipt_line_id` | 실입고 상세 | `BIGINT` | 허용 | — | FK `stock_receipt_line.id` |
| `stocktake_id` | 실사 | `BIGINT` | 허용 | — | FK `stocktake.id` |
| `revises_movement_id` | 정정 대상 변동 | `BIGINT` | 허용 | — | FK `stock_movement.id` |
| `reason` | 정정·취소 사유 | `VARCHAR(255)` | 허용 | — | — |
| `sale_unit_price_snapshot` | 당시 제안 단가 | `BIGINT` | 허용 | — | `≥ 0` |
| `sales_amount_delta` | 매출 증감액 | `BIGINT` | 허용 | — | — |

`UNIQUE (stock_balance_id, balance_version)`. 변동 후 수량 = 변동 전 수량 + 수량 증감이다. `INITIAL_STOCK`은 재고 행을 잠근 상태에서 기존 변동이 없을 때만 기록하며 수량 0도 이력으로 남긴다. 정정·취소에는 원본 변동 참조와 사유가 필수다. 판매 최초 행과 판매 조정 행에는 원 단위 매출 증감액을 기록한다.

판매 및 출고의 업무 식별자는 최초 재고 변동의 `id`를 사용한다. 정정·취소 행의 `revises_movement_id`는 직전 정정 행이 아니라 최초 원본 재고 변동을 참조한다.

원본 변동이 `CONSUMPTION_ISSUE` 또는 `OTHER_ISSUE`인 경우 기존 출고의 유효 수량은 원본과 해당 원본을 참조하는 정정·취소 행의 `quantity_delta` 합계에 음수를 곱하여 계산한다.

출고 정정에는 `CORRECTION`, 취소에는 `CANCELLATION`을 사용한다. 정정·취소의 소비 출고 여부는 원본 변동 유형으로 판단하며 출고 조정 행에는 판매 금액과 판매 단가를 저장하지 않는다.

정정·취소 시 현재고 행을 잠근 뒤 원본 변동, 기존 정정·취소 내역과 유효 수량을 다시 확인한다. 이미 취소된 기록은 다시 정정하거나 취소할 수 없다. 현재고 변경, 버전 증가 및 변동 이력 저장은 같은 트랜잭션에서 반영한다.

정정·취소 행의 업무일과 발생 시각은 실제 정정·취소 시점을 기록한다. 추천 소비량은 원본 업무일에 최종 유효 수량을 반영하고, 회전율은 조회 기간의 업무일에 해당하는 변동량을 합산한다.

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

### `payment` · 결제

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `owner_id` | 소유 점주 | `BIGINT` | 불가 | — | FK `owner.id` |
| `provider_code` | 결제사 코드 | `VARCHAR(32)` | 불가 | — | — |
| `request_key` | 멱등 요청 키 | `VARCHAR(100)` | 불가 | — | — |
| `merchant_order_id` | 상점 주문번호 | `VARCHAR(64)` | 불가 | — | UQ |
| `provider_payment_id` | 결제사 거래 식별자 | `VARCHAR(200)` | 허용 | — | 대소문자 구분 |
| `checkout_redirect_url` | 결제 화면 주소 | `TEXT` | 허용 | — | — |
| `amount` | 금액 | `BIGINT` | 불가 | — | `> 0` |
| `status` | 처리 상태 | `VARCHAR(32)` | 불가 | — | — |
| `failure_code` | 실패 코드 | `VARCHAR(32)` | 허용 | — | — |
| `requested_at` | 요청 시각 | `DATETIME(6)` | 불가 | — | — |
| `approved_at` | 승인 시각 | `DATETIME(6)` | 허용 | — | — |

`UNIQUE (owner_id, request_key)` 및 `UNIQUE (provider_code, provider_payment_id)`. `FAILED`에는 실패 코드가 필요하다. 카카오페이 결제 화면 주소는 동일 준비 요청의 응답에 재사용한다.

결제 준비가 완료된 `PENDING` 상태에서만 승인 처리에 진입할 수 있다. 승인 요청의 유효성과 결제사 거래 식별자를 확인한 뒤 `APPROVING`으로 원자적으로 변경하고 커밋한 후 결제사 승인 API를 호출한다. 토스페이먼츠의 결제 거래 식별자는 승인 호출 전에 저장한다.

`APPROVING` 상태에서는 결제 화면 취소·실패 요청으로 상태를 변경하지 않는다. 결제사의 확정 결과에 따라 `APPROVED` 또는 `FAILED`로 변경하며, 결과가 확인되지 않으면 `APPROVING`을 유지한다.

결제 승인 상태 변경과 이용권 생성은 같은 트랜잭션에서 반영한다.

### `entitlement` · 이용권

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `owner_id` | 소유 점주 | `BIGINT` | 불가 | — | FK `owner.id` |
| `payment_id` | 결제 | `BIGINT` | 불가 | — | FK `payment.id` · UQ |
| `acquired_at` | 이용권 획득 시각 | `DATETIME(6)` | 불가 | — | — |
| `starts_at` | 이용 시작 시각 | `DATETIME(6)` | 불가 | — | — |
| `expires_at` | 만료 시각 | `DATETIME(6)` | 불가 | — | — |

시작 시각 < 만료 시각이다. 이용권과 결제의 점주가 같아야 한다. 현재 유효 여부는 시간 구간과 성공한 환불로 산출한다.

결제 승인 진입, 환불 진입, 승인 결과 반영 및 환불 결과 반영은 점주 행에 대한 잠금을 기준으로 직렬화한다. 모든 처리에서 점주 행을 먼저 잠근 뒤 관련 결제·환불·이용권 데이터를 조회하고 변경한다.

같은 점주의 `APPROVING` 결제 또는 `PENDING` 환불이 존재하면 다른 결제의 승인과 다른 환불의 신규 처리를 시작하지 않는다. 기존 처리의 결과 확인과 동일 요청의 재전송 처리는 허용한다.

결제사 API는 진입 상태를 저장하고 DB 트랜잭션을 종료한 뒤 호출한다. 결과 반영 시 새로운 트랜잭션에서 점주 행을 잠그고 상태를 다시 확인한다. 결제사 API 응답을 기다리는 동안 DB 잠금을 유지하지 않는다.

### `refund` · 환불

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `payment_id` | 결제 | `BIGINT` | 불가 | — | FK `payment.id` |
| `request_key` | 멱등 요청 키 | `VARCHAR(100)` | 불가 | — | — |
| `provider_refund_id` | 결제사 환불 식별자 | `VARCHAR(128)` | 허용 | — | — |
| `amount` | 금액 | `BIGINT` | 불가 | — | `> 0` |
| `status` | 처리 상태 | `VARCHAR(32)` | 불가 | — | — |
| `requested_at` | 요청 시각 | `DATETIME(6)` | 불가 | — | — |
| `resolved_at` | 결과 확정 시각 | `DATETIME(6)` | 허용 | — | — |

`UNIQUE (payment_id, request_key)`. 금액은 결제 전액이다. 같은 결제의 처리 중이거나 성공한 환불은 최대 한 건이다.

환불 자격 확인과 `PENDING` 환불 생성은 점주 행을 잠근 동일 트랜잭션에서 수행한다. 결제 승인 또는 다른 환불이 처리 중이면 신규 환불을 시작하지 않는다.

결제사 결과가 확인되지 않으면 `PENDING`을 유지한다. 같은 요청 키의 재전송은 기존 환불 기록과 결제사 결과를 확인하며, 신규 환불 기록을 생성하지 않는다.

환불 성공 상태 반영과 이용권 유효 기간의 변경은 같은 트랜잭션에서 처리한다.

### `notification` · 알림

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `owner_id` | 소유 점주 | `BIGINT` | 불가 | — | FK `owner.id` |
| `store_id` | 점포 | `BIGINT` | 허용 | — | FK `store.id` |
| `item_id` | 품목 | `BIGINT` | 허용 | — | FK `item.id` |
| `type_code` | 알림 유형 | `VARCHAR(32)` | 불가 | — | — |
| `event_key` | 알림 발생 키 | `VARCHAR(191)` | 불가 | — | — |
| `notified_at` | 알림 발생 시각 | `DATETIME(6)` | 불가 | — | — |
| `header_visible` | 헤더 표시 여부 | `BOOLEAN` | 불가 | — | — |
| `read_at` | 읽은 시각 | `DATETIME(6)` | 허용 | — | — |

`UNIQUE (owner_id, event_key)`. 재고 알림은 점포·품목·상태·업무일, 이용권 알림은 최종 만료 시각·사전 일수로 발생 키를 구성한다.

### `email_delivery` · 이메일 발송

| 물리명 | 논리명 | SQL 타입 | NULL | 기본값 | 제약 |
|---|---|---|---|---|---|
| `id` | 식별자 | `BIGINT` | 불가 | — | PK · AUTO_INCREMENT |
| `notification_id` | 알림 | `BIGINT` | 불가 | — | FK `notification.id` · UQ |
| `status` | 처리 상태 | `VARCHAR(32)` | 불가 | — | — |
| `attempt_count` | 발송 시도 횟수 | `INT` | 불가 | `0` | `≥ 0` |
| `last_attempt_at` | 최종 발송 시도 시각 | `DATETIME(6)` | 허용 | — | — |
| `sent_at` | 발송 성공 시각 | `DATETIME(6)` | 허용 | — | — |

재시도는 동일 발송 행에 누적한다.

## 상태 코드

| 구분 | 저장 코드 |
|---|---|
| 기준 단위 | `EA`, `G`, `ML` |
| 날짜 유형 | `WEEKDAY`, `WEEKEND`, `PUBLIC_HOLIDAY` |
| 결제 상태 | `PENDING`, `APPROVING`, `APPROVED`, `FAILED`. `APPROVING`은 승인 처리 중이거나 결제사 결과가 확인되지 않은 내부 상태이며 공개 API에서는 `PENDING`으로 반환한다. |
| 결제사 | `KAKAOPAY`, `TOSS_PAYMENTS` |
| 점주 가입 방식 | `EMAIL`, `NAVER`, `GOOGLE` |
| 소셜 로그인 제공자 | `NAVER`, `GOOGLE` |
| 환불 상태 | `PENDING`은 결과가 확인되기 전 중복 요청을 제어하는 내부 상태다. 확정 결과는 `SUCCEEDED`, `FAILED`다. |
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
