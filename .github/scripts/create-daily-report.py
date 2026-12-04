"""StockFlow 일일 리포트를 게시하거나 API를 호출하지 않고 미리 본다."""

import argparse
import json
import os
import sys
from datetime import date, datetime, time
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen
from zoneinfo import ZoneInfo

ZONE = ZoneInfo("Asia/Seoul")
END_DATE = date(2026, 12, 29)
SCHEDULE_START = time(16, 30)
SCHEDULE_END = time(17, 50)
OWNER, REPO = "heebaek200", "stockflow"
MAIN_REF = "refs/heads/main"
CATEGORY = "일일 리포트"
TEMPLATE = Path(__file__).resolve().parents[1] / "templates" / "daily-report.md"

REPOSITORY = """
query($owner: String!, $repo: String!) {
  repository(owner: $owner, name: $repo) {
    id
    discussionCategories(first:25) { nodes { id name } }
  }
}
"""
DISCUSSIONS = """
query($owner: String!, $repo: String!, $category: ID!, $after: String) {
  repository(owner: $owner, name: $repo) {
    discussions(first: 100, after: $after, categoryId: $category) {
      nodes { title url }
      pageInfo { hasNextPage endCursor }
    }
  }
}
"""
CREATE = """
mutation($repository: ID!, $category: ID!, $title: String!, $body: String!) {
  createDiscussion(input: {repositoryId: $repository, categoryId: $category,
                           title: $title, body: $body}) {
    discussion { url }
  }
}
"""


class ReportError(RuntimeError):
    """워크플로 로그에 공개해도 되는 리포트 처리 오류를 표현한다."""


def posting_status(now, *, scheduled=False):
    """KST 게시 날짜와 요일·종료일·예약 게시 시간대를 확인한 결과를 반환한다."""
    local_now = now.astimezone(ZONE)
    day = local_now.date()
    if day > END_DATE:
        return day, "after the posting end date"
    if day.weekday() >= 5:
        return day, "weekend"
    if scheduled and not SCHEDULE_START <= local_now.time() < SCHEDULE_END:
        return day, "outside the scheduled posting window (16:30–17:50 KST, end exclusive)"
    return day, None


def graphql(token, query, **variables):
    """GraphQL 요청을 한 번 보내고 통신 실패와 GraphQL 오류를 호출자에게 전달한다."""
    request = Request(
        "https://api.github.com/graphql",
        data=json.dumps({"query": query, "variables": variables}).encode("utf-8"),
        headers={"Authorization": f"Bearer {token}", "Content-Type": "application/json"},
        method="POST",
    )
    try:
        with urlopen(request, timeout=20) as response:
            result = json.load(response)
    except HTTPError as error:
        raise ReportError(f"GitHub GraphQL HTTP {error.code}") from None
    except (URLError, OSError, ValueError) as error:
        raise ReportError(f"GitHub GraphQL response failed ({type(error).__name__})") from None

    if not isinstance(result, dict):
        raise ReportError("Invalid GitHub GraphQL response")
    if result.get("errors"):
        messages = "; ".join(str(item.get("message", "unknown error")) for item in result["errors"])
        raise ReportError("GitHub GraphQL: " + messages.replace(token, "[redacted]"))
    if not isinstance(result.get("data"), dict):
        raise ReportError("GitHub GraphQL response has no data")
    return result["data"]


def find_report(api, category, title):
    """카테고리의 토론 목록을 여러 페이지에 걸쳐 확인해 이미 게시된 글의 URL을 반환한다."""
    cursor = None
    seen = set()
    # 과거에 수동으로 게시한 리포트는 제목 앞에 마크다운 헤더 기호가 남아 있을 수 있다.
    titles = {title, f"# {title}"}
    while True:
        result = api(DISCUSSIONS, owner=OWNER, repo=REPO, category=category, after=cursor)
        page = (result.get("repository") or {}).get("discussions")
        if not page:
            raise ReportError("Discussion lookup returned no page")
        for discussion in page["nodes"]:
            if discussion["title"] in titles:
                if not discussion.get("url"):
                    raise ReportError("Existing daily report has no URL")
                return discussion["url"]
        page_info = page["pageInfo"]
        if not page_info["hasNextPage"]:
            return None
        cursor = page_info["endCursor"]
        if not cursor or cursor in seen:
            raise ReportError("Discussion pagination did not advance")
        seen.add(cursor)


def publish_report(api, title, body, *, check_before_create=None):
    """중복 조회와 직전 검사를 통과하면 한 번 게시하고, 불확실한 생성 결과는 재조회한다."""
    repository = api(REPOSITORY, owner=OWNER, repo=REPO).get("repository")
    if not repository or not repository.get("id"):
        raise ReportError("StockFlow repository ID was not found")
    categories = [
        node["id"]
        for node in repository["discussionCategories"]["nodes"]
        if node["name"] == CATEGORY
    ]
    if len(categories) != 1:
        raise ReportError(f"Cannot resolve the {CATEGORY} category")
    category = categories[0]
    existing = find_report(api, category, title)
    if existing:
        return "Already exists", existing

    if check_before_create:
        reason = check_before_create()
        if reason:
            return f"Skipped before creation: {reason}", None

    try:
        result = api(CREATE, repository=repository["id"], category=category, title=title, body=body)
        discussion = (result.get("createDiscussion") or {}).get("discussion") or {}
        if not discussion.get("url"):
            raise ReportError("Creation response has no discussion URL")
        return "Created", discussion["url"]
    except ReportError as creation_error:
        try:
            existing = find_report(api, category, title)
        except ReportError as lookup_error:
            raise ReportError(
                f"Creation not confirmed ({creation_error}); follow-up lookup failed ({lookup_error})"
            ) from None
        if existing:
            return "Found after an uncertain creation response", existing
        raise ReportError(f"Creation not confirmed ({creation_error}); no report found") from None


def run(clock, publish, environ, api_factory=graphql):
    """주입된 시계와 API를 사용해 예약 게시, 수동 게시 또는 미리보기를 실행한다."""
    scheduled = publish and environ.get("GITHUB_EVENT_NAME") == "schedule"
    now = clock().astimezone(ZONE)
    day, reason = posting_status(now, scheduled=scheduled)
    title = f"일일 리포트 — {day.isoformat()}"
    if not publish:
        print(f"Date (KST): {day}\nEligible: {reason or 'yes'}\nTitle: {title}")
        print(TEMPLATE.read_text(encoding="utf-8"))
        return
    if reason:
        print(f"Skipped at {now.isoformat()}: {reason}")
        return
    if environ.get("GITHUB_REPOSITORY") != f"{OWNER}/{REPO}" or environ.get("GITHUB_REF") != MAIN_REF:
        raise ReportError("Publishing is restricted to heebaek200/stockflow on refs/heads/main")
    token = environ.get("GITHUB_TOKEN")
    if not token:
        raise ReportError("GITHUB_TOKEN is missing")
    body = TEMPLATE.read_text(encoding="utf-8")

    def api(query, **variables):
        return api_factory(token, query, **variables)

    def check_before_create():
        """조회가 길어져 예약 게시 시간대나 리포트 날짜를 넘겼는지 확인한다."""
        checked_at = clock().astimezone(ZONE)
        checked_day, reason = posting_status(checked_at, scheduled=True)
        if checked_day != day:
            reason = "the report date changed during lookup"
        return f"{checked_at.isoformat()}: {reason}" if reason else None

    status, url = publish_report(
        api, title, body, check_before_create=check_before_create if scheduled else None
    )
    print(f"{status}: {url}" if url else status)


def main():
    """실제 시계를 사용하고 처리 오류가 발생하면 실패 종료 코드를 반환한다."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--publish", action="store_true", help="Publish instead of dry run")
    args = parser.parse_args()
    try:
        run(lambda: datetime.now(ZONE), args.publish, os.environ)
    except (ReportError, OSError, KeyError, TypeError, UnicodeError) as error:
        print(f"Daily report failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
