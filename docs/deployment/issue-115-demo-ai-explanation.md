# #115 시연 서버 발주 추천 AI 설명 연동

[이슈 #115](https://github.com/heebaek200/stockflow/issues/115) · [발주 추천 계약](../api-design.md#post-api-stores-storeid-recommendations) · [환경변수](../convention.md#프로파일과-환경변수)

## 00. 적용 범위

[배포 #14](https://github.com/heebaek200/stockflow/actions/runs/49734309501)는 [#55](https://github.com/heebaek200/stockflow/issues/55)의 [Gemini OpenAI 호환 API 연동](../../src/main/java/com/stockflow/stockflow/recommendation/config/RecommendationAiConfig.java)을 포함한다. [#54 추천 화면](https://github.com/heebaek200/stockflow/issues/54) 연결 전에는 기존 시연 HTTPS 주소의 API로 확인한다.

| [서버 설정](../../src/main/resources/application.yaml) | 시연 목표 |
|---|---|
| `AI_ENABLED` | `true` (기본값 `false`) |
| `GEMINI_MODEL` | [기술 검증 모델](../technical-validation/spring-ai-recommendation.md) `gemini-3.5-flash-lite` |
| `GEMINI_API_KEY` | 시연 전용 키. 설정 여부만 기록 |
| `AI_TIMEOUT` | 기본값 `10s` |

## 01. A·B의 실행 환경 확인

[운영 매뉴얼](aws-demo-operations.md#적용-환경)의 A·B Session Manager 셸에서 각각 실행한다. 실행 중인 백엔드의 환경변수와 이미지 참조만 읽는다. 원본 환경변수, 키, 서버 주소는 공유하지 않는다.

```bash
sudo python3 - <<'PY'
import json, subprocess
def docker(*args):
    return subprocess.check_output(["docker", *args], text=True).strip()

ids = docker("ps", "-q", "--filter", "label=com.docker.compose.service=backend").split()
if len(ids) != 1:
    raise SystemExit(f"STOP backend_count={len(ids)}")
cfg = json.loads(docker("inspect", "-f", "{{json .Config}}", ids[0]))
env = dict(x.split("=", 1) for x in cfg["Env"] if "=" in x)
digest = "sha256:8a1f66e5cb64feeb0e50f90affcdb3613289f286f77767efb6f717a1e6a2dacc"
print("release14", cfg["Image"].endswith("@" + digest),
      "demo", env.get("SPRING_PROFILES_ACTIVE") == "demo",
      "enabled", env.get("AI_ENABLED", "false").lower() == "true",
      "key_set", bool(env.get("GEMINI_API_KEY", "").strip()),
      "model_ok", env.get("GEMINI_MODEL") == "gemini-3.5-flash-lite",
      "timeout_ok", env.get("AI_TIMEOUT", "10s") == "10s")
PY
```

두 서버의 `release14`와 `demo`가 모두 `True`인지 확인한다. 나머지 항목은 변경 전 상태로 기록한다. `enabled=False`이면 키와 모델이 없어도 기동할 수 있다. 이 조회만으로 외부 호출 성공을 판정하지 않는다.

**2026-12-17 변경 전 조회 결과.** A·B 모두 `release14=True demo=True enabled=False key_set=False model_ok=False timeout_ok=True`였다. 실행 중인 두 백엔드 모두 AI가 비활성화돼 있고 키가 비어 있거나 미설정 상태다.

## 02. 시연용 Gemini 프로젝트와 키 준비

1. [Google AI Studio](https://aistudio.google.com/apikey)에서 시연 담당자가 관리하는 프로젝트를 선택한다. 기존 프로젝트가 보이지 않으면 **Dashboard → Projects → Import projects**로 가져온다. 전용 프로젝트가 없으면 새 프로젝트를 만든다. [Google 프로젝트 및 키 관리](https://ai.google.dev/gemini-api/docs/api-key)
2. 같은 프로젝트의 [사용 한도](https://aistudio.google.com/rate-limit?timeRange=last-28-days)에서 `gemini-3.5-flash-lite`와 요금 등급을 확인한다. [무료 등급](https://ai.google.dev/gemini-api/docs/pricing#gemini-3.5-flash-lite)을 우선 사용한다. 프로젝트 인증 요청이나 한도 0이 표시되면 결제 설정을 변경하지 않고 사유를 확인한다.
3. **API Keys**에서 해당 프로젝트의 시연 전용 키를 확인한다. 사용할 키가 없으면 **Create API key**로 한 개만 발급한다. A·B에 같은 키를 사용한다. [호출 한도](https://ai.google.dev/gemini-api/docs/rate-limits)는 프로젝트 단위로 적용된다.

계정과 키를 관리하는 담당자의 역할, 프로젝트 요금 등급, 키 준비 여부만 기록한다. 키를 채팅, 명령 인자, 저장소, Actions 로그, 이슈 또는 캡처에 남기지 않는다. A의 `/home/ubuntu/stockflow-demo/backend.env`와 B의 `/etc/stockflow/backend-b/backend.env`는 다음 단계에서 기존 설정과 복구 방법을 확인한 뒤 변경한다.

**2026-12-17 확인 결과.** #115 인프라 담당자가 `stockflow-demo` 프로젝트의 Google 계정과 발급한 API 키를 관리한다. Free Tier의 Gemini 3.5 Flash Lite 한도는 AI Studio의 해당 모델 차트 기준 분당 15회, 분당 입력 토큰 250,000개, 하루 500회다.

## 03. A·B 환경 파일 준비

배포가 진행 중이지 않을 때 A와 B의 Session Manager 셸에서 각각 아래 명령을 실행한다. 서버 표시가 맞는지 확인하고 `Gemini API key >`가 나온 뒤에만 같은 키를 입력한다. [입력 숨김](https://docs.python.org/3/library/getpass.html)을 사용할 수 없으면 중단한다. 기존 AI 설정이 있으면 덮어쓰지 않는다.

```bash
sudo python3 -c '
import getpass, json, os, re, subprocess, tempfile, warnings
from pathlib import Path

roots = {"A": Path("/home/ubuntu/stockflow-demo"), "B": Path("/etc/stockflow/backend-b")}
roles = [r for r in roots if (roots[r] / "compose.yaml").is_file()]
if len(roles) != 1:
    raise SystemExit("STOP server")
role = roles[0]
os.chdir(roots[role])
p = Path("backend.env")
if p.is_symlink() or not p.is_file():
    raise SystemExit("STOP backend.env")

def config():
    """Read the deployment environment without printing it."""
    raw = subprocess.check_output(["docker", "compose", "-f", "compose.yaml", "config", "--format", "json"],
                                  stderr=subprocess.DEVNULL)
    return json.loads(raw)["services"]["backend"]["environment"]

before = config()
old = p.read_bytes()
st = p.stat()
values = {"AI_ENABLED":"true", "GEMINI_MODEL":"gemini-3.5-flash-lite", "AI_TIMEOUT":"10s", "GEMINI_API_KEY":""}
if before.get("SPRING_PROFILES_ACTIVE") != "demo" or any(k in before for k in values):
    raise SystemExit("STOP check existing AI settings or profile")
warnings.simplefilter("error", getpass.GetPassWarning)
key = getpass.getpass(role + " Gemini API key > ")
if not re.fullmatch(r"[A-Za-z0-9_.-]{20,256}", key):
    raise SystemExit("STOP input")
values["GEMINI_API_KEY"] = key
extra = "".join(k + "=" + v + "\n" for k,v in values.items()).encode()
if p.read_bytes() != old:
    raise SystemExit("STOP file changed")
with tempfile.NamedTemporaryFile(dir=".", prefix="backend.env.before-sf115.", delete=False) as f:
    f.write(old)
    os.fchown(f.fileno(), st.st_uid, st.st_gid)
backup = Path(f.name)
print(role, "backup", backup.name, flush=True)
with tempfile.NamedTemporaryFile(dir=".", prefix=".sf115-", delete=False) as f:
    tmp = Path(f.name)
    f.write(old + (b"" if old.endswith(b"\n") else b"\n") + extra)
    os.fchown(f.fileno(), st.st_uid, st.st_gid)
try:
    tmp.replace(p)
    if config() != {**before, **values}:
        raise ValueError()
except BaseException:
    backup.replace(p)
    raise SystemExit("STOP original restored")
finally:
    tmp.unlink(missing_ok=True)
print(role, "READY")
'
```

`READY`는 기본 Compose 설정에서 네 항목만 변경됐다는 뜻이다. 두 서버의 백업 파일명을 구분해 보관한다. 한쪽이라도 실패하면 배포를 보류한다. 실행 중인 컨테이너는 변경하지 않는다.

배포 전에 준비를 취소할 때는 변경된 서버의 작업 디렉터리에서 해당 서버의 백업 파일을 `sudo cp -p -- 백업파일명 backend.env`로 복원한다. 배포 후에는 파일 복원 뒤 순차 재적용이 필요하다.

**2026-12-17 준비 결과.** 운영자가 A와 B에서 각각 `READY`를 확인했다. 두 서버의 환경 파일 준비가 끝났으며 실행 컨테이너 반영은 04절에서 확인한다.

## 04. 시연 환경 순차 배포

1. [Demo deployment](https://github.com/heebaek200/stockflow/actions/workflows/demo-deploy.yml)에서 **Run workflow**로 새 실행을 시작한다. 브랜치 `main`, `commit`은 배포 #14와 동일한 `98e9564e973cdc74898c60fab6e81e9147c5b73a`([Foundation CI #244 통과](https://github.com/heebaek200/stockflow/actions/runs/49727194490)), `mode`는 `deploy`를 사용한다. 키는 입력하지 않는다.
2. B와 A가 순서대로 ALB에 정상 복귀하고 공개 HTTPS 검사가 통과했는지 확인한다. 실패하거나 취소되면 [복구 기준](issue-86-alb-rolling-deployment.md#alb-recovery)을 따른다. 이미지 롤백만으로 변경한 환경 파일은 복원되지 않는다.
3. 배포 후 01절 명령에서 `digest`를 아래 다이제스트로 교체하고 `release14` 표시를 `release15`로 바꿔 A·B에서 실행한다. 양쪽 모두 여섯 항목이 `True`여야 한다. 실제 설명 생성은 05절에서 확인한다.

**2026-12-17 [Demo deployment #15](https://github.com/heebaek200/stockflow/actions/runs/49944007666) 성공.** [사전 검사](https://github.com/heebaek200/stockflow/actions/runs/49944007666/job/153939053817)에서 두 서버 모두 #14 이미지로 확인됐다. [배포 로그](https://github.com/heebaek200/stockflow/actions/runs/49944007666/job/153940032359)에서 B가 09:52:01에 정상 복귀한 뒤 09:52:05에 A 등록 해제를 시작했다. A는 09:58:34에 정상 복귀했다(KST). 공개 HTTPS의 로그인 화면·JS·CSS는 200, 미인증 `/api/auth/me`는 401을 반환했다.

백엔드 다이제스트 `sha256:8b9775f9f7f084d2cfa29ea0514a24cc36fdba49e926b9ee956ee9daee44c1ff`

**2026-12-17 적용 확인.** A·B에서 `release15`, `demo`, `enabled`, `key_set`, `model_ok`, `timeout_ok`가 모두 `True`였다.

## 05. 추천 응답 검증

### 05-1. 정상 설명 생성

로컬 PC의 저장소 루트에서 [시연 추천 확인 도구](../../deploy/demo/check_recommendation_ai.py)를 한 번 실행한다. [#88 시연 데이터](issue-88-demo-seed.md#06-3-추천-출처-확인)의 5번 점주 이메일과 비밀번호를 입력한다.

```powershell
python -B deploy/demo/check_recommendation_ai.py
```

모래 본점(`880013`) 에스프레소 원두(`881301`)의 예정 입고일은 한국 시간 기준 오늘이다.

- **자동 판정** — 로그인 200, 추천 201, 로그아웃 204, 이력 ID 존재, 품목과 예정 입고일 일치, 출처 `STORE_HISTORY`, 0 이상의 정수 권장량, 단위 `G`, 문자열 배열인 경고(빈 배열 허용), 비어 있지 않은 계산 근거·기본 설명·AI 설명을 확인한다. 하나라도 충족하지 못하면 실패 코드로 종료한다.
- **수동 확인** — AI 설명의 권장량·단위·경고가 추천 결과와 일치하는지 사람이 대조한다.

HTTP 201은 AI 설명이 없어도 이력을 저장한다. 응답이 끊기거나 설명이 없으면 반복 요청하지 않고 저장 이력과 해당 시각의 AI 처리 결과를 확인한다.

**2026-12-17 시연 HTTPS 결과.** 예정 입고일 2026-12-17, HTTP 201, `STORE_HISTORY`, 권장량 `18300 G`, 경고 없음, 로그아웃 204. 기본 설명과 AI 설명 모두 매장 소비 이력과 7일간의 수요를 근거로 같은 수량을 안내했다. AI 설명에 표시된 예상 소비량 22,884.5g과 안전재고 1,307.6857g에서 예상 가용재고 5,948g을 빼면 18,244.1857g이다. 최소 주문량 1g, 발주 단위 100g을 적용하면 18,300g이다.

#### A·B 서버별 정상 생성

2026-12-17 각 서버의 Session Manager에서 ALB를 거치지 않고 실행 중인 백엔드(`127.0.0.1:8080`)에 위와 같은 조건으로 한 번씩 요청했다. 검증 명령은 AI 활성화와 제한 시간 `10s`를 확인한 뒤 요청한다. 양쪽 이미지의 기준은 04절에서 확인한 배포 #15 다이제스트이며, 이번 응답 기록에는 이미지 출력이 포함되지 않았다.

| 서버 | 로그인 / 추천 / 로그아웃 HTTP | 출처 | 권장량 | 경고 | AI 설명 | HTTPS 기준과 비교한 SHA-256 |
|---|---|---|---|---|---|---|
| A | 200 / 201 / 204 | `STORE_HISTORY` | `18300 G` | `[]` | 생성 | 일치 |
| B | 200 / 201 / 204 | `STORE_HISTORY` | `18300 G` | `[]` | 생성 | 일치 |

비교 대상은 05-2절의 여섯 필드다. AI 설명은 서버별로 비어 있지 않은 문자열인지 확인했고 문구 자체는 비교에서 제외했다.

### 05-2. 외부 응답 실패 시 비교

- 같은 한국 업무일, 점포, 품목, 예정 입고일과 동일한 재고 조건에서 비교한다. 도구의 비교 SHA256은 아래 여섯 필드만 포함한다. 저장 ID, 산정 시각과 AI 문구는 제외한다.
- 정상 응답은 HTTP 201과 비어 있지 않은 `aiExplanation`을 확인한다. 외부 응답 실패 시 HTTP 201과 `aiExplanation=null`을 확인한다. 두 응답의 `recommendedQuantity`, `unit`, `sourceType`, `warnings`, `explanation`, `calculation`을 대조한다. AI 비활성화 또는 산출 불가(`NONE`)는 외부 장애 증빙에서 제외한다.

**배포 #15 기준 재현.** 다른 배포가 없을 때 B의 Session Manager 셸에서 아래 블록을 한 번 실행한다. 05-1절과 같은 5번 점주로 로그인한다. 임시 백엔드는 B의 루프백 임의 포트에서 실행하고 해당 컨테이너만 `AI_TIMEOUT=1ms`를 사용한다. 시연 RDS·Redis를 공유하며 추천 이력 한 건이 추가된다. ALB와 기존 컨테이너, 환경 파일은 변경하지 않는다.

정상 응답의 비교 SHA256은 `ab9fbcd1d97c2ebf4f1a46ec365d0f4cb817978b9b327366fc428e08cfd0ca29`다. 다른 날짜나 배포에서 재현할 때는 기준일, 비교값, 이미지 다이제스트를 해당 실행에 맞춘다.

```bash
sudo python3 -c '
import getpass, hashlib, http.client, json, os, re, subprocess, time, warnings
from contextlib import closing
from datetime import datetime, timedelta, timezone

os.chdir("/etc/stockflow/backend-b")
warnings.simplefilter("error", getpass.GetPassWarning)
day = "2026-12-17"
if datetime.now(timezone(timedelta(hours=9))).date().isoformat() != day:
    raise SystemExit("STOP baseline date")

def docker(*args):
    return subprocess.check_output(["docker", *args], text=True, stderr=subprocess.STDOUT).strip()

def post(path, body, token=None):
    headers = {"Origin":"https://stockflow-demo.duckdns.org", "Content-Type":"application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    with closing(http.client.HTTPConnection("127.0.0.1", port, timeout=30)) as c:
        c.request("POST", path, json.dumps(body), headers)
        r = c.getresponse()
        print(path, r.status)
        if r.status == 204:
            return r.status, None
        if r.status not in (200, 201):
            raise SystemExit("STOP HTTP")
        doc = json.load(r)
        if doc.get("code") != "SUCCESS":
            raise SystemExit("STOP response")
        return r.status, doc["data"]

login = {"email":input("5번 점주 이메일 > ").strip(), "password":getpass.getpass("비밀번호 > ")}
cid = subprocess.check_output(["docker", "compose", "run", "--rm", "-d", "-T", "--no-deps", "--pull", "never",
             "--name", "stockflow-sf115-timeout", "--label", "stockflow.check=sf115-timeout",
             "--publish", "127.0.0.1::8080", "-e", "AI_TIMEOUT=1ms", "backend"], text=True, stderr=subprocess.DEVNULL).strip()
if not re.fullmatch("[0-9a-f]{64}", cid):
    raise SystemExit("STOP container")
try:
    if not docker("inspect", "-f", "{{.Config.Image}}", cid).endswith("@sha256:8b9775f9f7f084d2cfa29ea0514a24cc36fdba49e926b9ee956ee9daee44c1ff"):
        raise SystemExit("STOP image")
    addr = docker("port", cid, "8080/tcp")
    if not re.fullmatch(r"127\.0\.0\.1:[0-9]+", addr):
        raise SystemExit("STOP port")
    port = int(addr.split(":")[1])
    for _ in range(45):
        try:
            with closing(http.client.HTTPConnection("127.0.0.1", port, timeout=2)) as c:
                c.request("GET", "/internal/deploy/ready")
                if c.getresponse().status == 204:
                    break
        except (OSError, http.client.HTTPException):
            pass
        time.sleep(2)
    else:
        raise SystemExit("STOP readiness")
    _, auth = post("/api/auth/owners/login", login)
    token = auth["accessToken"]
    try:
        status, d = post("/api/stores/880013/recommendations", {"itemId":881301,"expectedReceiptOn":day}, token)
        fields = ("recommendedQuantity","unit","sourceType","warnings","explanation","calculation")
        data = json.dumps({k:d[k] for k in fields}, sort_keys=True, ensure_ascii=False)
        same = hashlib.sha256(data.encode()).hexdigest() == "ab9fbcd1d97c2ebf4f1a46ec365d0f4cb817978b9b327366fc428e08cfd0ca29"
        print(d["recommendedQuantity"], d["unit"], d["sourceType"], "same", same, "ai_null", d["aiExplanation"] is None)
        outcomes = re.findall(r"AI outcome=([A-Z_]+)", docker("logs", cid))
        print("outcome", outcomes)
        if status != 201 or not same or d["aiExplanation"] is not None or outcomes != ["TIMEOUT"]:
            raise SystemExit("CHECK")
    finally:
        if post("/api/auth/logout", {}, token)[0] != 204:
            raise SystemExit("CHECK logout")
finally:
    subprocess.run(["docker", "rm", "-f", cid], check=True, stdout=subprocess.DEVNULL)
    print("temporary container removed")
'
```

`TIMEOUT`, 추천 201, `same True`, `ai_null True`, 로그아웃 204와 임시 컨테이너 제거를 확인한다.

**세션 중단 시 정리.** 임시 컨테이너도 시연 알림 스케줄러를 실행할 수 있다. B에 다시 접속해 다른 검증이 진행 중이지 않은지 확인하고 아래 명령으로 이름과 라벨이 모두 일치하는 임시 컨테이너만 제거한다. 재요청 전 기존 추천 이력을 확인한다.

```bash
cid=$(sudo docker ps -aq --no-trunc --filter 'name=^/stockflow-sf115-timeout$' \
    --filter 'label=stockflow.check=sf115-timeout') &&
if [ -n "$cid" ]; then
    sudo docker rm -f "$cid"
else
    echo '정리할 검증 컨테이너 없음'
fi
```

**2026-12-17 장애 검증 결과.** B의 임시 컨테이너에서 점주 로그인 200, AI 호출 `TIMEOUT` 1건과 추천 201을 확인했다. `aiExplanation`은 `null`이었고 권장량은 `18300 G`, 출처는 `STORE_HISTORY`였다. `same True`로 05-1절의 권장량·단위·출처·경고·기본 설명·계산 근거가 모두 유지됐음을 확인했다. 로그아웃 204 후 임시 컨테이너를 제거했다.

## 06. 검증 기록

| 일자(KST) | 범위 | 결과 |
|---|---|---|
| 2026-12-17 | 로컬 | AI 설정 6건, 클라이언트 17건, 설명 렌더링 5건, 호출 제어 4건, 모의 HTTP 5건 통과. 실제 Gemini 호출 없음 |
| 2026-12-17 | 시연 A·B | 01절 변경 전 조회 완료 |
| 2026-12-17 | Gemini 계정 | 시연 전용 키 발급 및 무료 등급 확인 |
| 2026-12-17 | 환경 파일 | A·B 모두 `READY` 확인 |
| 2026-12-17 | 배포 #15 | 순차 배포 및 공개 HTTPS 검사 통과 |
| 2026-12-17 | 실행 환경 | A·B 모두 04절 여섯 항목 통과 |
| 2026-12-17 | 정상 생성 | 05-1절 시연 HTTPS에서 AI 설명과 기본 설명의 권장량 일치 |
| 2026-12-17 | 서버별 정상 생성 | 05-1절 A·B 직접 요청 모두 AI 설명 생성, 여섯 필드의 SHA-256이 시연 HTTPS 결과와 일치 |
| 2026-12-17 | 외부 응답 실패 | 05-2절 시간 초과 시 AI 설명만 생략하고 추천 201 및 여섯 필드 일치 확인 |
