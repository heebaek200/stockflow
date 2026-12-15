# 목록 작성일시가 다음 날로 바뀐 문제

[#175](https://github.com/heebaek200/stockflow/issues/175) · [#90](https://github.com/heebaek200/stockflow/issues/90) · [재현 및 검토](reproduce.md)

## 발견

엔티티 대신 목록용 네이티브 프로젝션을 사용한 뒤, 첫 측정 전 응답 검사를 통과하지 못했다. 전체·작성자 2종·제목의 두 페이지씩 모두 HTTP 200이었으나 160개 응답 항목의 작성일시가 9시간 늦었다. 나머지 필드와 순서, 전체 건수는 일치했다. 이 시도에는 측정값이 없다.

| 글 300000 | UTC 응답 |
|---|---|
| [기존 엔티티](evidence/utc.json) | 2026-12-01T16:39:59Z |
| [전환 직후](evidence/utc.json) | 2026-12-02T01:39:59Z |
| [수정 후](evidence/utc.json) | 2026-12-01T16:39:59Z |

## 원인과 수정

MySQL DATETIME(6)에 UTC 시각을 저장한다. 세션은 +00:00, Hibernate JDBC 시간대는 UTC, 직접 JDBC 시간 매핑은 활성 상태였다. JVM은 Asia/Seoul이었다. 격리 DB에서 16:39:59.123456을 읽었을 때 JDBC 직접 조회와 엔티티의 LocalDateTime은 일치했지만 네이티브 결과의 내부 LocalDateTime은 getter 호출 전부터 다음 날 01:39:59.123456이었다. 서비스가 여기에 UTC 오프셋을 붙여 시간 차이가 그대로 노출됐다. Timestamp 변환 과정의 JVM 시간대 개입과 일치하는 현상이며 드라이버 내부 호출 전체를 추적한 것은 아니다.

[수정 전 SELECT](evidence/utc.json)와 [수정 후 SELECT](evidence/queries.json)를 비교한다. [PostRow](../../src/main/java/com/stockflow/stockflow/board/repository/OwnerPostRepository.java)는 SELECT에서 작성일시만 문자로 받아 LocalDateTime으로 파싱한다. 정렬은 원래 DATETIME 열을 사용한다. 저장값과 전역 설정을 유지하고 시간 차이를 하드코딩하지 않았다.

## 재검증

[통합 테스트](../../src/test/java/com/stockflow/stockflow/board/OwnerBoardApiIntegrationTest.java)의 `listProjectionMatchesEntityUtcTimestamp`로 마이크로초까지 비교했다. 수정 전 서울에서 실패했고 수정 후 UTC와 Asia/Seoul에서 통과했다. 실제 API 8개 조건도 첫 기준과 전체 data 객체가 일치해 성능 검증을 재개했다.
