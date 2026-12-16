# 백엔드 통합 테스트

저장소 루트에서 실행합니다.

## 개발·시연 초기 데이터 검증

Foundation CI의 `backend` 작업은 빌드 후 초기 데이터 검증을 별도로 실행합니다. 테스트가 하나라도 건너뛰어지면 검증이 실패합니다.
Windows와 Linux에서 같은 검증을 실행하려면 Docker와 PowerShell 7.4 이상을 준비하고 `pwsh -NoProfile -File ./scripts/demo-data/verify.ps1`을 실행합니다.
전용 MySQL 8.4와 Redis를 임시로 띄워 `DemoSeedIntegrationTest`에서 잘못된 환경·DB 거부, 동명 프로시저 보존, 충돌 시 롤백, 재실행 시 기록 보존, 재고 수량·버전, 로그인·권한과 추천 출처를 검증한 뒤 두 컨테이너를 종료합니다.
테스트에서만 MySQL과 앱의 기준일을 한국 시간 2027년 1월 30일로 고정합니다. 여울 정원점의 당일·익일 입고와 재고가 충분한 품목, 여울 본점의 28일 소비 이력에 대해 계산 근거와 최종 발주량을 사전 계산값과 비교합니다.
나루 본점에서는 [신규 공급분](recommendation.md#추천-출처-전환)의 입고 전후와 다음 날 마감·해제에 따른 추천 출처와 수량을 검증합니다.

## 가입·인증과 DB 제약 검증

MySQL과 Redis가 실행 중인 테스트 환경에서는 `RUN_FOUNDATION_INTEGRATION=true`를 설정하고 `./gradlew clean build`를 실행하면 이메일 확인·가입·JWT와 DB
제약을 함께 검증합니다. 테스트는 스키마를 새로 생성하므로 테스트 전용 DB를 지정합니다.

## 스키마 버전 관리 검증

스키마 버전 관리 통합 테스트는 격리된 MySQL 8.4에서 실행합니다. `stockflow_schema_test` DB를 준비하고, 테스트를 실행할 터미널에서
`SCHEMA_TEST_DB_URL`, `SCHEMA_TEST_DB_USERNAME`, `SCHEMA_TEST_DB_PASSWORD`를 설정합니다.
테스트 계정은 전용 인스턴스에서 임시 DB를 생성·삭제할 수 있어야 합니다.

Windows PowerShell에서는 아래 명령을 실행합니다.

```powershell
.\gradlew.bat test --tests "*CommonSchemaVersioningTests" --rerun-tasks
```

`build/reports/tests/test/index.html`에서 `CommonSchemaVersioningTests`가 통과했고 건너뛴 테스트가 없는지 확인합니다.
