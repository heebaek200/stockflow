# 점주 전체 게시판 트러블슈팅

[구현 #175](https://github.com/heebaek200/stockflow/issues/175) · [팀 사례 #90](https://github.com/heebaek200/stockflow/issues/90) · [측정 명세](../qa/board-performance.md)

| 사례 | 확인할 근거 |
|---|---|
| [정렬 개선 후에도 API가 느리고 인덱스 추가로 퇴행](issue175-regression.md) | [기존 쿼리 비교표](evidence/before-comparison.md), [실행 계획](evidence/before-plans.csv) |
| [네이티브 프로젝션 전환 후 UTC 작성일시 오차](issue175-utc.md) | [수정 전후 ID와 시각](evidence/utc.json) |
| [조회 분리 후 인덱스 재선정](issue175-result.md) | [개선 쿼리 비교표](evidence/after-comparison.md), [실행 계획](evidence/after-plans.csv) |

[재현 명령과 교차 리뷰 기록](reproduce.md)

## 증빙 읽는 법

- [실제 SQL](evidence/queries.json)은 최초와 최종 목록·COUNT의 바인딩 결과와 최종 작성자 조회를 담는다. 접두 검색은 포함 검색의 제목 패턴만 바꾼 SQL 대조군이다.
- [표본](evidence/samples.csv)은 목록·COUNT·API의 측정 순서, 소요 시간, Performance Schema 검사 행 수와 서버 시간을 추린 자료다. `original`은 최초 기준이다. `before-`는 JOIN을 사용한 이전 쿼리, `after-`는 개선 쿼리다. 1·2·3은 누적 단계이며 `before-final1`은 중간 결론, `after-final123`은 최종 반복이다. `all/kim/lee/contains/prefix`는 전체·김하늘·이서준·제목 포함·접두이고 p 뒤 숫자는 페이지다.
- [요청별 SELECT](evidence/calls.csv)는 최초와 개선 쿼리 단계의 연결별 SELECT 횟수 및 API 내부 COUNT 서버 시간을 기록한다. [변동성](evidence/variability.csv)은 API별 편차와 단계 전후 호스트 여유 메모리를 보여준다.
- [환경과 지문](evidence/environment.json)에는 단계별 실제 인덱스, 앱 JAR 해시, 가상 데이터 지문과 응답 data 전체의 정규화 해시가 있다. 응답 해시는 Python `json.dumps(responses, sort_keys=True)`의 UTF-8 바이트 기준이다.
- 두 계획 표의 노드별 행 수는 반복당 평균이다. 총 처리량을 볼 때 해당 노드의 rows와 loops를 곱한다. 상하위 노드의 행 수를 합하지 않는다. 표의 검사 행 수는 Performance Schema 원값이라 스킵 스캔의 실제 처리량은 실행 계획으로 확인한다.
