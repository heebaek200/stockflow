"""시연 5번 점주로 본점 원두 추천을 한 번 요청해 설명과 계산 근거를 확인한다."""

import getpass
import hashlib
import http.client
import json
import warnings
from contextlib import closing
from datetime import datetime, timedelta, timezone

HOST = "stockflow-demo.duckdns.org"
KST = timezone(timedelta(hours=9))


def post(path, body, expected_status, token=None):
    """시연 호스트에만 요청하고 오류 시 응답 본문과 인증 정보를 출력하지 않는다."""
    headers = {"Origin": "https://" + HOST, "Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    with closing(http.client.HTTPSConnection(HOST, timeout=40)) as conn:
        conn.request("POST", path, json.dumps(body), headers)
        response = conn.getresponse()
        if response.status != expected_status:
            if expected_status == 201 and response.status == 200:
                raise SystemExit("추천 HTTP 200 산출 불가. AI 장애로 판정하지 않습니다.")
            raise SystemExit(f"{path} HTTP {response.status}")
        if response.status == 204:
            return 204, None
        doc = json.load(response)
        if doc.get("code") != "SUCCESS" or not isinstance(doc.get("data"), dict):
            raise SystemExit(f"{path} 응답 형식 확인 필요")
        return response.status, doc["data"]


def report(status, data, day):
    """이력마다 달라지는 ID, 산정 시각과 AI 문구를 제외한 비교값을 출력한다."""
    print("추천 HTTP", status, "예정 입고일", day, "출처", data.get("sourceType"))
    if not data.get("id"):
        raise SystemExit("추천 이력 ID 누락")
    if data["itemId"] != 881301 or data["expectedReceiptOn"] != day:
        raise SystemExit("품목 또는 예정 입고일 불일치")
    if data["sourceType"] != "STORE_HISTORY":
        raise SystemExit("추천 출처 불일치. 본점 원두의 매장 이력을 확인하세요.")
    fields = ("recommendedQuantity", "unit", "sourceType", "warnings", "explanation", "calculation")
    basis = {name: data[name] for name in fields}
    qty = basis["recommendedQuantity"]
    if type(qty) is not int or qty < 0 or not basis["calculation"] or not basis["explanation"].strip():
        raise SystemExit("수량 또는 기본 근거 확인 필요")
    if basis["unit"] != "G":
        raise SystemExit("원두 추천 단위 불일치. G 단위를 확인하세요.")
    alerts = basis["warnings"]
    if not isinstance(alerts, list) or not all(isinstance(item, str) for item in alerts):
        raise SystemExit("추천 경고는 문자열 배열이어야 합니다.")
    payload = json.dumps(basis, sort_keys=True, ensure_ascii=False).encode()
    print("권장량", qty, basis["unit"], "경고", basis["warnings"])
    print("기본 설명", basis["explanation"])
    print("비교 SHA256", hashlib.sha256(payload).hexdigest())
    ai = data["aiExplanation"]
    if not isinstance(ai, str) or not ai.strip():
        raise SystemExit("AI 설명 생성 실패. 재요청 전에 저장 이력과 AI 처리 결과를 확인하세요.")
    print("AI 설명", ai)


def main():
    """점주 인증 후 추천 이력을 최대 한 건 생성하고 로그아웃한다."""
    warnings.simplefilter("error", getpass.GetPassWarning)
    print("시연 호스트", HOST)
    _, auth = post("/api/auth/owners/login", {
        "email": input("5번 점주 이메일 > ").strip(),
        "password": getpass.getpass("비밀번호 > "),
    }, 200)
    token = auth["accessToken"]
    try:
        day = datetime.now(KST).date().isoformat()
        status, data = post("/api/stores/880013/recommendations",
                            {"itemId": 881301, "expectedReceiptOn": day}, 201, token)
        report(status, data, day)
    finally:
        status, _ = post("/api/auth/logout", {}, 204, token)
        print("로그아웃 HTTP", status)


if __name__ == "__main__":
    try:
        main()
    except (OSError, http.client.HTTPException, KeyError, ValueError, AttributeError, TypeError) as error:
        raise SystemExit(f"{type(error).__name__} 발생. 재요청 전 저장 이력을 확인하세요.") from None
