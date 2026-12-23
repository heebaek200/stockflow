# 수동 테스트 — 실행 환경·다중 서버

공통 기반 · [공통 가이드](README.md)

- 설계 계약 · [프로파일과 환경변수](../convention.md#프로파일과-환경변수) · [통합 검증 기준](../convention.md#통합-검증-기준)
- 선행 이슈 · [#19](https://github.com/heebaek200/stockflow/issues/19), [#21](https://github.com/heebaek200/stockflow/issues/21), [#22](https://github.com/heebaek200/stockflow/issues/22), [#23](https://github.com/heebaek200/stockflow/issues/23)
- 준비 · 검증 전용 DB·Redis와 AWS 애플리케이션 서버 2대, 배포 및 로그 접근
- 실행 기록 · 2026-12-22 KST · AWS 시연 환경, 로컬 Docker Compose 격리 환경과 MySQL Workbench
- 시연 배포 커밋 · `8a5c147de62c27aaf4944efa4facb23eca639686` · A·B 실행 이미지 대조 근거는 02d 참조

## 검증 항목

| ID · 사례 | 실행 | 기대 결과 | 상태 · 실제 결과 · 증빙 |
|---|---|---|---|
| INFRASTRUCTURE-01 · 새 환경 실행 | README에 따라 Docker로 의존 서비스를 기동·재기동하고 애플리케이션을 실행한다. | 정상 기동하며 프로파일별 DB·Redis와 데이터 분리가 확인된다. | PASS · 01a~01c. 로컬 MySQL·Redis 재기동, Mailpit 수신, 백엔드의 격리 MySQL·Redis 사용을 확인했다. |
| INFRASTRUCTURE-02 · 배포·공유 환경 | CI/CD 결과와 배포 URL을 확인하고 두 서버가 검증용 공유 DB·Redis에 연결되는지 확인한다. | 검증 URL이 열리고 각 서버와 공유 자원의 연결 증빙이 남는다. 인증 결과는 account.md에 기록한다. | PASS · 02a~02f. 현재 HTTPS·ALB 상태, A·B의 실행 이미지와 공유 RDS·Redis 연결을 확인했다. |
| INFRASTRUCTURE-03 · 스키마·장애 | 두 서버 동시 기동과 격리 환경의 Redis·MySQL 연결 오류 및 복구를 확인한다. | 스키마가 중복 적용되지 않고 장애·복구 및 데이터 보존 결과를 확인한다. | PASS · 03a~03f. 시연 스키마와 A·B 설정을 확인했고, 격리 환경에서 MySQL·Redis 장애 복구와 DB 스키마 변경 없는 동시 기동을 검증했다. |
| INFRASTRUCTURE-04 · 조건부 · 운영 구조 | 해당 구조를 채택했다면 서버 한 대 종료, 무중단 배포, 신·구 버전 공존을 확인한다. | 채택된 구성의 설계 기준을 충족한다. | 순차 배포와 B 대상 복구는 기존 증빙으로 PASS · 04a~04b. 전체 인스턴스 종료와 신·구 버전 호환성은 보류 · 04c~04d. |
| INFRASTRUCTURE-05 · 조건부 · 부하 기준 | 검증 환경과 팀 합의 부하 기준이 준비되면 단시간 요청 증가를 확인한다. | 합의한 응답 시간·오류 기준을 충족한다. | 보류 · 05a. 저장소에서 팀 합의 부하와 응답 시간·오류 판정 기준을 찾지 못했다. |

## [#82](https://github.com/heebaek200/stockflow/issues/82) 시나리오별 실행 기록

- 신규 검증 12건 통과, 기존 배포·구성 증빙 5건 확인, 조건부 검증 3건 보류

| 번호 | 검증 항목 | 확인 범위 | 판정 | 결과·증빙 |
|---|---|---|---|---|
| 01a | INFRASTRUCTURE-01 | 별도 로컬 Compose 프로젝트에서 MySQL·Redis를 기동하고 같은 프로젝트의 두 서비스만 재기동한다. | PASS | `stockflow-qa82`의 MySQL(33382)·Redis(6382)는 최초 기동과 재기동 후 모두 `healthy`였다. Redis는 `PONG`을 반환했다. 초기 비밀번호 생성 명령은 사용 중인 PowerShell에서 지원되지 않았고, Compose는 기존 설정 입력을 사용해 기동했다. |
| 01b | INFRASTRUCTURE-01 | `local` 프로파일로 백엔드를 기동하고 HTTP 응답과 격리 MySQL 연결을 확인한다. | PASS | 2026-12-22 로그에서 `local` 활성화와 Tomcat 18082 초기화를 확인했다. 빈 DB의 외래 키 삭제 경고가 있었으나, 이후 `/api/auth/me`는 HTTP 401을 반환했다. 격리 MySQL 33382 연결과 `owner`, `store`, `stock_receipt_request`, `stock_movement` 테이블 4개를 확인했다. |
| 01c | INFRASTRUCTURE-01 | 로컬 Mailpit으로 테스트 점주 가입을 확인하고 로그인 전후 격리 Redis 6382의 세션 수를 대조한다. | PASS | Mailpit에서 인증 메일을 확인했다. 가입은 HTTP 201, 로그인과 인증된 현재 계정 조회는 HTTP 200을 반환했다. 격리 Redis의 로그인 세션은 0→1이었다. |
| 02a | INFRASTRUCTURE-02 | 배포 대상 커밋, CI 통과, A·B 순차 배포, 배포 직후 공개 HTTPS | PASS · 기존 배포 기록 | 2026-12-22 07:34 KST에 완료된 배포의 산출물 커밋은 `8a5c147de62c27aaf4944efa4facb23eca639686`이다. Foundation CI 확인, 산출물 빌드·발행, B 복귀 후 A 교체, 공개 HTTPS 검증이 성공했다. [Demo deployment](https://github.com/heebaek200/stockflow/actions/runs/50912827659) |
| 02b | INFRASTRUCTURE-02 | 두 서버의 공유 데이터 연결 이력 | 확인 · 기존 구성 기록 | #85에서 두 백엔드의 공유 RDS·Redis 설정과 B의 사설 Redis 연결을 확인했다. 현재 연결은 02e~02f에 기록했다. 교차 인증 결과는 [계정 QA](account.md) 범위다. [서버 구성과 검증 기록](../deployment/issue-85-aws-two-app-servers.md) |
| 02c | INFRASTRUCTURE-02 | 현재 데모 공개 HTTPS와 ALB 대상 A·B 상태를 읽기 전용으로 확인한다. | PASS | 시크릿 창에서 로그인 화면이 정상 표시됐다. 미인증 `GET /api/auth/me`는 HTTP 401 `UNAUTHENTICATED`를 반환했다. AWS 콘솔에서 A와 B 모두 `Healthy`였다. |
| 02d | INFRASTRUCTURE-02 | A·B의 실행 중인 백엔드 이미지 다이제스트를 정상 배포의 ECR 이미지와 대조한다. | PASS | A·B 모두 `running=true`였고, 실행 이미지 다이제스트 `sha256:885428dd0627406819f8dd8526c706a24d53bf77f06cba460f78a0c0abf8267a`가 [ECR 발행 기록](https://github.com/heebaek200/stockflow/actions/runs/50912827659/job/157162464926)과 일치했다. |
| 02e | INFRASTRUCTURE-02 | A·B 백엔드의 MySQL 설정 대상과 현재 연결을 읽기 전용으로 대조한다. | PASS | 두 백엔드의 RDS 엔드포인트와 DB 이름 `stockflow`가 일치했다. 두 서버 모두 같은 DNS 주소를 반환했고 각각의 백엔드에서 그 주소의 TCP 3306으로 연결된 세션을 확인했다. |
| 02f | INFRASTRUCTURE-02 | A의 공유 Redis가 응답하는지 확인하고 A·B 백엔드의 Redis 연결 대상을 대조한다. | PASS | A의 Redis가 `PONG`을 반환했다. A 백엔드의 연결은 Redis 컨테이너 주소, B 백엔드의 연결은 같은 Redis의 A 호스트 게시 주소와 일치했다. |
| 03a | INFRASTRUCTURE-03 | 기존 데모 DB 스키마 조회 | 확인 · 기존 스키마 기록 | #86 순차 배포 전에 시연 RDS의 V005·V006 스키마가 계약과 일치했다. 이번 스키마 조회, 격리 장애 복구와 동시 기동 결과는 03b~03f에 기록했다. [#86 12절](../deployment/issue-86-alb-rolling-deployment.md#12-순차-배포-전-시연-db-확인) |
| 03b | INFRASTRUCTURE-03 | 로컬 백엔드를 유지한 채 `stockflow-qa82`의 격리 MySQL만 정지·재시작한다. 미등록 테스트 계정의 로그인 응답과 점주 행 수를 전후 비교한다. | PASS | 로그인 응답은 정지 전 401, 정지 중 500, 복구 후 401이었다. Workbench에서 점주 행 수가 유지된 것을 확인했다. |
| 03c | INFRASTRUCTURE-03 | 로컬 테스트 점주가 로그인한 뒤 `stockflow-qa82`의 격리 Redis를 정상 정지·재시작한다. 같은 세션으로 현재 계정 조회를 진행한다. | PASS · 지연 관찰 | 최초 시도는 클라이언트의 45초 제한으로 종료됐다. 백엔드에 `QueryTimeoutException`과 Redis 재연결이 기록됐다. 90초 제한으로 재시험해 정지 전 HTTP 200, 정지 중 60초 후 HTTP 500, 복구 후 같은 세션으로 HTTP 200을 확인했다. |
| 03d | INFRASTRUCTURE-03 | 시연 RDS에서 V005의 실입고 요청 테이블과 V006의 발주 단위 컬럼·제약을 읽기 전용으로 확인한다. | PASS | `stock_receipt_request`가 존재했다. `purchase_order_line.base_unit`은 `varchar(32) nullable=YES`이며 CHECK 제약은 `NULL`, `EA`, `G`, `ML`을 허용했다. |
| 03e | INFRASTRUCTURE-03 | A·B 백엔드의 활성 프로파일과 스키마 관련 환경변수 재정의를 조회한다. | PASS · 설정 조회 | A·B 모두 `PROFILE=demo`, `DDL_AUTO=unset`, `SQL_INIT_MODE=unset`, `APPLICATION_JSON=unset`이었다. 확인한 환경변수에는 `demo`의 Hibernate 기본값 `validate`를 덮어쓴 값이 없다. |
| 03f | INFRASTRUCTURE-03 | 격리 MySQL에 두 백엔드를 `demo`·`validate`로 동시에 기동하고 기동 전후의 스키마 정의와 데이터 행 수를 대조한다. | PASS | 두 백엔드의 미인증 요청이 모두 HTTP 401이었다. 기동 구간이 겹쳤고, 조회한 스키마 정의와 점주·점포 행 수는 전후 동일했다. |
| 04a | INFRASTRUCTURE-04 | 내부 ALB 순차 배포 중 공개 HTTPS 연속성 | PASS · 기존 측정 | 2026-12-15 B가 정상 복귀한 뒤 A를 교체했다. 배포 전·중·후 화면과 인증 API를 포함한 683건이 성공했고 연결 실패·타임아웃·5xx는 각각 0건이었다. [#86 14절](../deployment/issue-86-alb-rolling-deployment.md#14-정상-순차-배포) |
| 04b | INFRASTRUCTURE-04 | B 대상 상태 검사 실패 시 복구와 공개 HTTPS 연속성 | PASS · 기존 장애 시험 | 2026-12-15 B가 상태 검사에 실패한 뒤 복구돼 `Healthy`로 돌아왔고 A는 계속 요청을 처리했다. 공개 요청 844건 중 연결 실패·타임아웃·5xx는 각각 0건이었다. 시험 워크플로는 의도한 실패로 종료됐다. 전체 EC2 종료와 신·구 버전 호환성은 별도 확인 범위다. [#86 15절](../deployment/issue-86-alb-rolling-deployment.md#15-b의-alb-상태-검사-실패와-복구) |
| 04c | INFRASTRUCTURE-04 | EC2 인스턴스 한 대 전체 종료 시 서비스 동작 | TODO · 보류 | 이번 검증에서는 전체 EC2를 종료하지 않았다. A 전체 장애 시 공개 Nginx와 공유 Redis가 함께 중단되는 제약은 [운영 설계](../deployment/issue-86-alb-rolling-deployment.md#02-2-배포-중-유지할-서비스와-장애-범위)에 기록돼 있다. |
| 04d | INFRASTRUCTURE-04 | 공유 DB를 사용하는 신·구 버전 동시 운용 호환성 | TODO · 보류 | 순차 배포의 연속성은 04a에서 확인했다. 신·구 버전의 독립적인 교차 호환성 시험은 이번에 보류했다. |
| 05a | INFRASTRUCTURE-05 | 합의된 부하에서 응답 시간과 오류 비율 측정 | TODO · 보류 | 요청량, 측정 구간, 허용 응답 시간·오류율 기준을 합의한 뒤 격리 검증 환경에서 진행한다. |

### 발견 사항

| 번호 | 시나리오 | 분류 | 관찰 및 제안 |
|---|---|---|---|
| 01 | 01c | UX 개선 제안 | 점주 가입 인증 메일에 StockFlow 브랜드를 적용하고 인증번호, 유효 시간과 요청하지 않았을 때의 안내를 쉽게 구분할 수 있도록 메일 레이아웃을 개선한다. 알림 메일 UI도 함께 확인한다. [계정 QA](account.md) · [알림 QA](notification.md) |
| 02 | 03c | 장애 응답 지연 | 격리 Redis 정지 중 인증 요청은 60초 후 HTTP 500을 반환했다. 45초 제한의 클라이언트는 그 전에 시간 초과됐다. Redis 복구 뒤 동일 세션은 유지됐다. |

## [#249](https://github.com/heebaek200/stockflow/issues/249) · Redis 장애 응답 재검증

2026-12-22 KST · 로컬 백엔드와 격리 Docker Compose의 Redis 7.4에서 측정했다. [Redis 설정](../convention.md#프로파일과-환경변수)은 연결 `3s`, 명령 `5s`를 적용했다. 한 번 로그인한 뒤 같은 액세스 토큰으로 `GET /api/auth/me`를 호출했다.

| 시점 | HTTP 상태 | 응답 코드 | 소요 시간 |
|---|---|---|---:|
| Redis 정지 전 | 200 | `SUCCESS` | 118 ms |
| Redis 정지 중 | 500 | `INTERNAL_ERROR` | 5,031 ms |
| 같은 Redis 재시작 후 | 200 | `SUCCESS` | 3,257 ms |

정지 중 45초 미만에 보호 요청이 거절됐고 응답의 `data`는 `null`이었다. 재시작 후 같은 토큰으로 동일한 계정을 조회했다.
