#!/usr/bin/env bash

# Check the demo SPA and API without printing URLs, response bodies, or headers.
verify_demo_https() (
  local origin=$1 work response kind path mime frontend_only=false
  shift
  if [[ ${1:-} == --frontend-only ]]; then frontend_only=true; shift; fi
  work=$(mktemp -d) || return 1
  trap 'rm -f "$work/index.html" "$work/assets" "$work/body"; rmdir "$work"' EXIT

  response=$(curl --silent --max-time 8 --output "$work/index.html" --write-out '%{http_code}\t%{content_type}' \
    "$@" "$origin/login") || { echo 'HTTPS /login request failed.'; return 1; }
  if [[ "$response" != $'200\ttext/html' && "$response" != $'200\ttext/html;'* ]]; then
    echo 'HTTPS /login must return 200 with HTML.'
    return 1
  fi

  # During rollback the proxied API belongs to B, not the detached A.
  if [[ $frontend_only == false ]]; then
    response=$(curl --silent --max-time 8 --output /dev/null --write-out '%{http_code}' \
      "$@" "$origin/api/auth/me") || { echo 'HTTPS /api/auth/me request failed.'; return 1; }
    [[ "$response" == 401 ]] || { echo 'HTTPS /api/auth/me must return 401.'; return 1; }
    echo 'HTTPS /api/auth/me 401.'
  fi

  if ! python3 - "$work/index.html" "$origin" > "$work/assets" 2>/dev/null <<'PY'
import re
import sys
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import urldefrag, urljoin, urlsplit


class EntryAssets(HTMLParser):
    """Collect executable scripts and styles linked by the served entry page."""

    def __init__(self, origin):
        super().__init__()
        self.origin = urlsplit(origin)
        self.assets = set()

    def handle_starttag(self, tag, attributes):
        attrs = dict(attributes)
        rel = (attrs.get("rel") or "").lower().split()
        if tag == "script" and attrs.get("src"):
            kind, reference = "js", attrs["src"]
        elif tag == "link" and attrs.get("href") and "stylesheet" in rel:
            kind, reference = "css", attrs["href"]
        elif tag == "link" and attrs.get("href") and "modulepreload" in rel:
            kind, reference = "js", attrs["href"]
        elif tag == "link" and attrs.get("href") and "icon" in rel:
            kind, reference = "icon", attrs["href"]
        elif tag == "link" and attrs.get("href") and "preload" in rel and attrs.get("as") == "font":
            kind, reference = "font", attrs["href"]
        else:
            return

        url, _ = urldefrag(urljoin(self.origin.geturl() + "/login", reference))
        asset = urlsplit(url)
        if (asset.scheme, asset.netloc) != (self.origin.scheme, self.origin.netloc):
            return
        if any(ord(char) < 32 or ord(char) == 127 for char in url):
            raise ValueError("Invalid asset URL")
        self.assets.add((kind, url))


parser = EntryAssets(sys.argv[2])
parser.feed(Path(sys.argv[1]).read_text(encoding="utf-8"))
if not {"js", "css"} <= {kind for kind, _ in parser.assets}:
    sys.exit(1)
sys.stdout.reconfigure(newline="\n")
for kind, url in sorted(parser.assets):
    print(kind, url, sep="\t")
PY
  then
    echo 'HTTPS entry HTML must reference same-origin JavaScript and CSS.'
    return 1
  fi

  while IFS=$'\t' read -r kind path; do
    response=$(curl --silent --globoff --max-time 8 --output "$work/body" \
      --write-out '%{http_code}\t%{content_type}' "$@" "$path") || {
      echo "HTTPS $kind asset request failed."
      return 1
    }
    mime=${response#*$'\t'}
    mime=${mime%%;*}
    if [[ "${response%%$'\t'*}" != 200 || ! -s "$work/body" ]]; then
      echo "HTTPS $kind asset must return 200 with a body."
      return 1
    fi
    case "$kind:$mime" in
      js:application/javascript|js:text/javascript|css:text/css|icon:image/svg+xml) ;;
      font:font/woff2|font:application/octet-stream)
        # Some Nginx installations use the default binary MIME type for WOFF2.
        [[ $(head -c 4 "$work/body") == wOF2 ]] || { echo 'Invalid WOFF2 font.'; return 1; } ;;
      *) echo "HTTPS $kind asset returned an unexpected Content-Type."; return 1 ;;
    esac
    if head -c 512 "$work/body" | grep -aiEq '^[[:space:]]*<(html([[:space:]>])|!doctype[[:space:]]+html)'; then
      echo "HTTPS $kind asset returned HTML."
      return 1
    fi
  done < "$work/assets"
  echo 'HTTPS verified: /login 200, JavaScript and CSS 200.'
)
