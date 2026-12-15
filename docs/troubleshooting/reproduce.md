# #175 재현과 교차 리뷰

[사례 목록](README.md) · [측정 명세](../qa/board-performance.md) · [수집기](../../scripts/board-performance/query_perf.py)

## 저장된 표본 검산

저장소 루트에서 Python 3.11로 실행한다. DB에 연결하지 않고 10개 상태에서 목록 10개·COUNT 10개·API 8개의 중앙값과 p95를 계산한다. 각 그룹의 앞 5회는 예열이다.

```python
import csv, json, statistics
from pathlib import Path
from collections import defaultdict
e = Path("docs/troubleshooting/evidence")
groups = defaultdict(list)
with (e / "samples.csv").open(encoding="utf8") as f:
    for r in csv.DictReader(f):
        groups[r["stage"], r["case"], r["kind"]].append((int(r["iteration"]), float(r["ms"])))
assert len(groups) == 280
for key, rows in groups.items():
    assert [n for n, ms in rows] == list(range(1, 36))
    times = sorted(ms for n, ms in rows if n > 5)
    print(*key, round(statistics.median(times), 2), round(times[28], 2))
utc = json.loads((e / "utc.json").read_text(encoding="utf8"))
assert utc["entity"]["responses"] == utc["fixed"]["responses"]
runs = json.loads((e / "environment.json").read_text(encoding="utf8"))["runs"]
assert len({v["response_sha256"] for v in runs.values()}) == 1
```

## 독립 환경에서 재현

측정 당시 기반 커밋은 `01f1be7b7c99b6487f341cfde0fafbd9cbcb73ba`이며 게시판은 당시 미커밋 상태였다. 현재 PR은 최종 인덱스 정의까지 포함한다. 아래 절차는 같은 데이터와 개선 쿼리를 재현한다. 과거 JAR는 배포하지 않는다. 최초 병목의 SQL은 [original](evidence/queries.json)에서 같은 조건의 문장을 골라 EXPLAIN과 EXPLAIN ANALYZE로 대조한다. 이전 API 시간은 저장된 표본으로 검산한다.

Windows PowerShell, Python 3.11.5, Corretto 21.0.11 및 Docker Desktop을 사용한다. 이 브랜치의 깨끗한 별도 복제본과 새 Docker 환경에서만 실행한다. `stockflow-board-perf` 프로젝트와 전용 볼륨이 이미 있거나 33375·6395·18077 포트가 사용 중이면 진행하지 않는다. 수집기는 일반 로그와 Performance Schema의 이력을 초기화한다. 공용·개발·운영 DB에서는 실행하지 않는다.

```powershell
$s = 'scripts/board-performance'
$py = 'build/board-perf-venv/Scripts/python.exe'
$env:PYTHONUTF8='1'
python -m venv build/board-perf-venv
& $py -m pip install -r "$s/requirements.txt"
$env:BOARD_PERF_DB_PASSWORD=[guid]::NewGuid().ToString('N')
$env:BOARD_PERF_OWNER_PASSWORD=[guid]::NewGuid().ToString('N')
$env:BOARD_PERF_SIGNING_KEY=[Convert]::ToBase64String([guid]::NewGuid().ToByteArray()+[guid]::NewGuid().ToByteArray())
docker compose -f "$s/compose.yaml" up -d
docker compose -f "$s/compose.yaml" ps
# MySQL 준비 후 비어 있는 전용 DB에서만 초기화한다.
& $py -B "$s/query_perf.py" init
function Invoke-BoardReviewSql([string]$sql) {
    $sql | docker exec -i stockflow-board-perf-mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot stockflow_board_perf'
    if ($LASTEXITCODE) { throw '전용 DB 명령 실패' }
}
Invoke-BoardReviewSql 'SHOW INDEX FROM owner_post'
# 방금 만든 빈 재현 DB에서만 최종 스키마의 후보 3개를 제외한다. PK와 FK는 유지한다.
Invoke-BoardReviewSql 'ALTER TABLE owner_post DROP INDEX brd1, DROP INDEX brd2, DROP INDEX brd3'
& $py -B "$s/query_perf.py" seed --out build/review-seed
& $py -B "$s/query_perf.py" verify --out build/review-seed
.\gradlew.bat bootJar
Copy-Item build/libs/stockflow-0.0.1-SNAPSHOT.jar build/libs/board-query-utc.jar
Start-Process powershell.exe -WindowStyle Hidden -ArgumentList '-NoProfile -File scripts/board-performance/start-utc.ps1' -RedirectStandardOutput build/review-app.log -RedirectStandardError build/review-app.err
```

앱 기동을 확인한 뒤 같은 터미널에서 실행한다. 시드 167, 점주 901명, 글 30만 건, 논리 삭제 3만 건, 접두 활성 27,000건, 포함 활성 54,000건이다. 점주 901로 요청하며 점포와 이용권이 없다. 앱은 dev 및 validate, 힙 512MiB~1GiB, CPU 2개다. MySQL 8.4.13은 2 CPU, 2GiB, 버퍼 풀 512MiB다.

```powershell
function Measure-BoardReviewStage([string]$stage) {
    Invoke-BoardReviewSql 'SHOW INDEX FROM owner_post'
    $out = "build/review-$stage"
    $options = @()
    if ($stage -ne 'baseline') { $options = @('--compare-to','build/review-baseline') }
    & $py -B "$s/query_perf.py" measure --stage $stage --out $out @options
    if ($LASTEXITCODE) { throw '수집 중단' }
    & $py -B "$s/check_evidence.py" $out
    if ($LASTEXITCODE) { throw '검산 실패' }
}
Measure-BoardReviewStage baseline
Invoke-BoardReviewSql 'ALTER TABLE owner_post ADD INDEX brd1(deleted_at,created_at,id)'
Measure-BoardReviewStage 1
Invoke-BoardReviewSql 'ALTER TABLE owner_post ADD INDEX brd2(owner_id,deleted_at,created_at,id)'
Measure-BoardReviewStage 2
Invoke-BoardReviewSql 'ALTER TABLE owner_post ADD INDEX brd3(deleted_at,title)'
Measure-BoardReviewStage 3
Measure-BoardReviewStage final123
```

매 단계에서 SHOW INDEX, 통계 갱신, 실제 SQL 수집, 실행 계획 및 단독 SQL·HTTP 순차 측정이 이어진다. SQL은 execute 직전부터 fetchall까지, HTTP는 GET 직전부터 본문 수신까지 잰다. 계획 수집 시간은 제외한다. 일반 로그는 SQL 수집 때만 켠다. API는 8조건, 접두는 SQL 전용 2조건이다. 순위 방식 p95는 30개 중 29번째이며 이상값을 제거하지 않는다. 단계별 40그룹에는 작성자 관련 SQL 12개도 포함된다. 요청 스레드의 격리 수준 확인 SELECT는 횟수에 포함한다. 다른 연결의 세션 조회를 분리하기 전 중단된 두 시도는 완료 표본에 섞지 않았다.

## 교차 리뷰 기록

2026-12-15에 팀장 [heebaek200](https://github.com/heebaek200)이 `9e55fa5`를 검토했다. [PR #183 검토 원문](https://github.com/heebaek200/stockflow/pull/183#issuecomment-7727934255)에서 최초 제출 커밋 `7182864`와 검토 커밋의 애플리케이션 구현과 측정 스크립트가 동일함을 확인했다.

### 팀장 독립 환경에서 직접 재현한 항목

Amazon Corretto 21.0.13.1, Python 3.12.14, MySQL 8.4.13(2 CPU, 2GiB, 버퍼 풀 512MiB)에서 시드 167로 별도 데이터를 생성했다. 가상 점주 901명, 글 300,000건 중 논리 삭제 30,000건, 활성 270,000건이었다. 활성 글은 김하늘 27,000건, 이서준 동명이인 합계 540건, 제목 접두 27,000건, 제목 포함 54,000건이었다. 게시글 SHA-256 지문이 [제출 자료](evidence/environment.json)와 일치했다.

| 사례 | 독립 확인 결과 |
|---|---|
| [초기 병목과 퇴행](issue175-regression.md) | 최초 전체 목록은 30만 행을 스캔하고 정렬했다. 후보 1을 적용한 기존 COUNT는 작성자 PK를 27만 회 조회했다. 후보 2를 추가한 기존 목록은 작성자 901명부터 탐색한 뒤 정렬했다. |
| [UTC 작성일시](issue175-utc.md) | 수정된 API 8개 조건의 공개 필드, 글 순서, 전체 건수와 작성일시 160건을 대조했다. 전체 응답 지문이 일치했다. |
| [최종 인덱스](issue175-result.md) | 전체 첫 페이지는 brd1 역방향 20행, 전체 COUNT는 brd2 스킵 스캔 27만 행이었다. 제목 COUNT는 brd3에서 접두 패턴으로 27,000행을 범위 조회했고 포함 패턴으로 활성 270,000행을 검사했다. |

제목 COUNT는 독립 환경에서 반복 측정했다. 포함 검색이 처음에는 brd1을 선택한 경우도 있었으나 통계 갱신과 예열을 포함한 두 차례 재검증에서는 모두 brd3를 선택했다. 검토자는 선행 와일드카드의 범위 검색 제한과 최종 인덱스 선정 근거가 타당하다고 판단했다.

### 제출 표본으로 검산한 항목

검토자는 [samples.csv](evidence/samples.csv)의 9,800개 표본을 280개 그룹으로 나누고 그룹별 예열 5회를 제외한 30회의 중앙값과 p95를 다시 계산했다. 모든 그룹이 [기존 쿼리 비교표](evidence/before-comparison.md)와 [개선 쿼리 비교표](evidence/after-comparison.md)의 해당 값과 일치했다. 모든 인덱스 단계의 SQL·API 소요 시간을 독립 환경에서 다시 측정한 것은 아니다.

### 리뷰 지적 사항과 작성자 수정 후 확인

| 지적 | 검토 커밋에서 재현된 문제 | 수정과 재확인 |
|---|---|---|
| P2 페이지 번호 상한 | 글·댓글 목록 모두 size=1에서 21,474,837과 Long.MAX_VALUE에 200을 반환했다. | 게시판 두 목록에 고정 상한을 적용했다. size 1과 100 각각에서 21,474,836은 200과 빈 목록, -1·21,474,837·Long.MAX_VALUE는 400과 VALIDATION_FAILED, page, OUT_OF_RANGE를 확인했다. |
| P3 말머리 코드 | 기본 콜레이션에서 free, Free, Frée가 CHECK를 통과했다. | category에 utf8mb4_0900_bin을 적용했다. Hibernate 생성 DB, 신규 스키마, V007·V008 이후 V009를 적용한 DB에서 QUESTION·INFO·FREE 저장 성공과 free·Free·Frée·UNKNOWN 거절을 확인했다. |

수정 후 작성자가 [API 테스트](../../src/test/java/com/stockflow/stockflow/board/OwnerBoardApiIntegrationTest.java) 2건과 [스키마 테스트](../../src/test/java/com/stockflow/stockflow/board/OwnerBoardSchemaIntegrationTest.java) 1건을 실행해 모두 통과했다. [V009](../../src/main/resources/db/migration/V009__owner_post_category_collation.sql)는 기존 행도 다시 검사한다. 격리 DB에 위반 값 free를 넣은 경우 적용에 실패하고 원래 값이 보존됐다. 기존 검증 전용 DB의 말머리 위반은 읽기 전용 확인 결과 0건이었다. 이 수정에 대한 팀장 재검토는 아직 진행되지 않았다.
