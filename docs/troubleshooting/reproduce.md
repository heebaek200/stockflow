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

## 검토 요청

작성자 외 팀원 1명이 아래 내용을 PR에 기록해 주세요. 이 절차의 독립 재현과 교차 리뷰는 아직 완료되지 않았다.

- 사용한 커밋, JVM과 MySQL 버전, 호스트 자원, 재현한 범위와 날짜를 남긴다.
- 최초 작성자 PK 반복, 후보 2 적용 후 작성자 우선 JOIN, 최종 스킵 스캔의 실제 행 수를 대조한다. 제목 접두와 포함 COUNT의 범위 차이를 확인한다.
- 8개 조건의 공개 필드·작성일시·순서·전체 건수와 데이터 지문을 확인한다. 비교표에서 기준이 바뀌는 지점과 성능이 떨어진 조건을 검토한다.
- 원시 로그나 비밀값은 게시하지 않는다. 결과가 다르면 조건·계획·편차, 수정 내용 및 재검증 결과를 남긴다.

| 사례 | 검토자·일자 | 근거·의견 | 반영·재확인 |
|---|---|---|---|
| 초기 병목과 퇴행 | 대기 | 미확인 | 미확인 |
| UTC 매핑 | 대기 | 미확인 | 미확인 |
| 최종 인덱스 | 대기 | 미확인 | 미확인 |
