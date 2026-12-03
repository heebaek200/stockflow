# 수동 테스트 — 실행 환경·다중 서버

공통 기반 · [공통 가이드](README.md)

- 설계 계약 · [프로파일과 환경변수](../convention.md#프로파일과-환경변수) · [통합 검증 기준](../convention.md#통합-검증-기준)
- 선행 이슈 · [#19](https://github.com/heebaek200/stockflow/issues/19), [#21](https://github.com/heebaek200/stockflow/issues/21), [#22](https://github.com/heebaek200/stockflow/issues/22), [#23](https://github.com/heebaek200/stockflow/issues/23)
- 준비 · 검증 전용 DB·Redis와 AWS 애플리케이션 서버 2대, 배포 및 로그 접근
- 실행 기록 · 담당자 / 리뷰어 / 일시 / 환경 / 대상 커밋

## 검증 항목

| ID · 사례 | 실행 | 기대 결과 | 상태 · 실제 결과 · 증빙 |
|---|---|---|---|
| INFRASTRUCTURE-01 · 새 환경 실행 | README에 따라 Docker로 의존 서비스를 기동·재기동하고 애플리케이션을 실행한다. | 정상 기동하며 프로파일별 DB·Redis와 데이터 분리가 확인된다. | TODO |
| INFRASTRUCTURE-02 · 배포·공유 환경 | CI/CD 결과와 배포 URL을 확인하고 두 서버가 검증용 공유 DB·Redis에 연결되는지 확인한다. | 검증 URL이 열리고 각 서버와 공유 자원의 연결 증빙이 남는다. 인증 결과는 account.md에 기록한다. | TODO |
| INFRASTRUCTURE-03 · 스키마·장애 | 두 서버 동시 기동과 격리 환경의 Redis·MySQL 연결 오류 및 복구를 확인한다. | 스키마가 중복 적용되지 않고 장애·복구 및 데이터 보존 결과를 확인한다. | TODO |
| INFRASTRUCTURE-04 · 조건부 · 운영 구조 | 해당 구조를 채택했다면 서버 한 대 종료, 무중단 배포, 신·구 버전 공존을 확인한다. | 채택된 구성의 설계 기준을 충족한다. | TODO |
| INFRASTRUCTURE-05 · 조건부 · 부하 기준 | 검증 환경과 팀 합의 부하 기준이 준비되면 단시간 요청 증가를 확인한다. | 합의한 응답 시간·오류 기준을 충족한다. | TODO |
