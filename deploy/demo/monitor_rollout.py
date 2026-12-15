"""시연 HTTPS 화면과 점주 대시보드의 연속 응답을 로컬 CSV에 기록한다."""

import csv
import getpass
import json
import sys
import tempfile
import time
import warnings
from collections import Counter
from datetime import datetime, timezone
from http.client import HTTPException
from urllib.error import HTTPError
from urllib.request import HTTPRedirectHandler, HTTPCookieProcessor, Request, build_opener

DEMO_ORIGIN = "https://stockflow-demo.duckdns.org"


class NoRedirect(HTTPRedirectHandler):
    """리다이렉트가 원래 응답을 가리거나 인증 정보를 전달하지 않도록 한다."""

    def redirect_request(self, *args):
        return None


def probe(client, path, token=None, body=None):
    """재시도 없이 응답을 분류하고 성공한 API의 데이터만 반환한다."""
    headers = {"Origin": DEMO_ORIGIN}
    if token:
        headers["Authorization"] = "Bearer " + token
    if body is not None:
        headers["Content-Type"] = "application/json"
        body = json.dumps(body).encode()
    request = Request(DEMO_ORIGIN + path, data=body, headers=headers)
    try:
        with client.open(request, timeout=5) as response:
            if response.status != 200:
                return str(response.status), None
            if path == "/login":
                html = response.read()
                if response.headers.get_content_type() == "text/html" and b'id="root"' in html and b'<script' in html:
                    return "200", None
            else:
                doc = json.load(response)
                if doc.get("code") == "SUCCESS" and isinstance(doc.get("data"), dict):
                    return "200", doc["data"]
            return "invalid", None
    except HTTPError as error:
        error.close()
        return str(error.code), None
    except (OSError, HTTPException) as error:
        return ("timeout" if isinstance(getattr(error, "reason", error), TimeoutError) else "connection"), None
    except (ValueError, AttributeError):
        return "invalid", None


def monitor(log):
    """최초 로그인 세션으로 같은 점포를 조회하고 갱신 실패 시 재로그인하지 않는다."""
    client = build_opener(NoRedirect(), HTTPCookieProcessor())
    writer = csv.writer(log)
    writer.writerow(["utc", "request", "result"])
    counts = Counter()

    def sample(name, path, **kwargs):
        """주소·계정·응답 본문을 제외한 측정 결과를 즉시 저장한다."""
        stamp = datetime.now(timezone.utc).isoformat(timespec="milliseconds")
        result, data = probe(client, path, **kwargs)
        writer.writerow([stamp, name, result])
        log.flush()
        counts["5xx" if result.startswith("5") else result] += 1
        if result != "200":
            print(stamp, name, result)
        return result, data

    warnings.simplefilter("error", getpass.GetPassWarning)
    print("로그인 대상", DEMO_ORIGIN)
    email = input("점주 이메일: ").strip()
    _, auth = sample("login", "/api/auth/owners/login",
                     body={"email": email, "password": getpass.getpass("점주 비밀번호: ")})
    if not auth or not auth.get("accessToken"):
        raise SystemExit("로그인 실패")
    token = auth["accessToken"]
    renew = time.monotonic() + 600
    _, me = sample("me", "/api/auth/me", token=token)
    stores = ((me or {}).get("ownerContext") or {}).get("activeStoreIds")
    if not stores:
        raise SystemExit("활성 점포가 있는 점주 계정을 확인하세요.")
    path = f"/api/stores/{int(stores[0])}/dashboard"
    rounds = 0
    try:
        while True:
            if time.monotonic() >= renew:
                _, auth = sample("refresh", "/api/auth/refresh", body={})
                if not auth or not auth.get("accessToken"):
                    raise SystemExit("세션 갱신 실패")
                token = auth["accessToken"]
                renew = time.monotonic() + 600
            page, _ = sample("page", "/login")
            api, _ = sample("dashboard", path, token=token)
            rounds += 1
            if rounds == 1 and (page, api) != ("200", "200"):
                raise SystemExit("초기 조회 실패. 배포 보류")
            if rounds == 1 or rounds % 10 == 0:
                print(f"측정 {rounds}회 화면={page} 대시보드={api} 실패={sum(counts.values()) - counts['200']}")
            time.sleep(2)
    except KeyboardInterrupt:
        pass
    finally:
        print(f"완료 {rounds}회 연결 실패={counts['connection']} 타임아웃={counts['timeout']} "
              f"5xx={counts['5xx']} 전체 실패={sum(counts.values()) - counts['200']}")
        print("기록", log.name)


if __name__ == "__main__":
    if len(sys.argv) != 1:
        raise SystemExit("시연 주소는 고정되어 있습니다. 인자 없이 실행하세요.")
    with tempfile.NamedTemporaryFile("w", prefix="rollout-", suffix=".csv", delete=False, newline="") as output:
        monitor(output)
