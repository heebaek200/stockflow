#!/usr/bin/env bash
set -Eeuo pipefail
umask 077

# Deploy a digest-pinned release from ECR. SSM supplies the arguments on the demo host.
if ! declare -F verify_demo_https > /dev/null; then
  source "$(dirname -- "$0")/verify-demo-https.sh"
fi
backend_digest=$1
frontend_digest=$2
origin=$3
mode=$4
[[ "$backend_digest" =~ ^sha256:[0-9a-f]{64}$ && "$frontend_digest" =~ ^sha256:[0-9a-f]{64}$ ]]
[[ "$origin" =~ ^https://[A-Za-z0-9.-]+$ ]]
[[ "$mode" == deploy || "$mode" == test-rollback ]]

# Let the runner restore B if A cannot even prepare its recovery directory.
trap 'printf "DEPLOY_FAILED_STAGE=baseline\nDEPLOY_RESULT=before-switch\n"' EXIT
cd /home/ubuntu/stockflow-demo
exec 9>/var/lock/stockflow-demo-deploy.lock
flock -n 9 || { echo 'Another StockFlow deployment is in progress.'; exit 1; }

web_root=/var/www/stockflow
[[ -d "$web_root" && ! -L "$web_root" && -s "$web_root/index.html" ]]
work=$(mktemp -d /var/www/.stockflow-release.XXXXXX)
: > "$work/deploy.log"
exec 2>> "$work/deploy.log"
printf 'DEPLOY_RECOVERY_DIR=%s\n' "$work"
override="$work/backend.yaml"
stage=baseline
backend_switched=false
candidate=
archive_container=
public_files=()

# Write only the image override so the original Compose environment and networks are reused.
write_override() {
  printf 'services:\n  backend:\n    image: "%s"\n' "$1" > "$2"
}

if ! declare -F wait_backend >/dev/null; then
  source "$(dirname -- "$0")/verify-backend.sh"
fi

# Restore the two old components if promotion has started. Leave a failed run failed after recovery.
finish() {
  local status=$? restored=true path
  trap - EXIT INT TERM
  set +e
  if [[ -d "$work/docker-config" ]]; then rm -f "$work/docker-config/config.json"; fi
  if [[ -n "$candidate" ]]; then docker rm -f "$candidate" > /dev/null 2>&1; fi
  if [[ -n "$archive_container" ]]; then docker rm -f "$archive_container" > /dev/null 2>&1; fi
  if (( status != 0 )); then
    printf 'DEPLOY_FAILED_STAGE=%s\n' "$stage"
    if [[ -s "$work/previous-frontend/index.html" ]]; then
      # Fixed URLs must match the restored entry page, including on first install.
      for path in "${public_files[@]}"; do
        if [[ -f "$work/previous-frontend/$path" ]]; then
          cp -p "$work/previous-frontend/$path" "$work/restore-public" &&
            mv -Tf "$work/restore-public" "$web_root/$path" || restored=false
        else
          rm -f -- "$web_root/$path" || restored=false
        fi
      done
      # Keep both generations of hashed assets reachable even during rollback.
      cp -p "$work/previous-frontend/index.html" "$work/restore-index" &&
        mv -Tf "$work/restore-index" "$web_root/index.html" || restored=false
    fi
    if [[ "$backend_switched" == true ]]; then
      docker compose -f compose.yaml -f "$work/previous-backend.yaml" up -d --no-deps --pull never backend \
        >> "$work/deploy.log" 2>&1 && wait_backend 127.0.0.1:8080 previous || restored=false
      if [[ "$restored" == true ]] &&
        [[ $(docker inspect --format '{{.Image}}' "$(docker compose ps -q backend)") == "$previous_id" ]] &&
        verify_demo_https "$origin" --frontend-only --connect-to '::127.0.0.1:' >> "$work/deploy.log" 2>&1; then
        echo 'DEPLOY_RESULT=rolled-back'
      else
        echo 'DEPLOY_RESULT=rollback-unverified'
      fi
    else
      echo 'DEPLOY_RESULT=before-switch'
    fi
  fi
  exit "$status"
}
trap finish EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

previous_container=$(docker compose ps -q backend)
previous_image=$(docker inspect --format '{{.Config.Image}}' "$previous_container")
[[ "$previous_image" =~ ^[0-9]{12}\.dkr\.ecr\.ap-southeast-2\.amazonaws\.com/stockflow-demo[:@] ]]
previous_id=$(docker inspect --format '{{.Image}}' "$previous_container")
[[ $(docker image inspect --format '{{.Id}}' "$previous_image") == "$previous_id" ]]
repository=${previous_image%%/stockflow-demo*}/stockflow-demo
backend_image="$repository@$backend_digest"
frontend_image="$repository@$frontend_digest"
write_override "$previous_image" "$work/previous-backend.yaml"
if ! verify_demo_https "$origin" --connect-to '::127.0.0.1:' >> "$work/deploy.log" 2>&1; then
  exit 1
fi

stage=verify-redis
[[ $(docker compose exec -T redis redis-cli PING 2>> "$work/deploy.log") == PONG ]]

stage=pull-images
mkdir "$work/docker-config"
aws ecr get-login-password --region ap-southeast-2 | docker --config "$work/docker-config" login \
  --username AWS --password-stdin "${repository%/*}" >> "$work/deploy.log" 2>&1
docker --config "$work/docker-config" pull "$backend_image" >> "$work/deploy.log" 2>&1
docker --config "$work/docker-config" pull "$frontend_image" >> "$work/deploy.log" 2>&1
docker --config "$work/docker-config" logout "${repository%/*}" >> "$work/deploy.log" 2>&1
if [[ "$mode" == test-rollback && $(docker image inspect --format '{{.Id}}' "$backend_image") == "$previous_id" ]]; then
  echo 'Choose a compatible commit that builds a different backend image for the rollback test.'
  exit 1
fi

stage=verify-schema-and-startup
write_override "$backend_image" "$override"
candidate=$(docker compose -f compose.yaml -f "$override" run -d --no-deps --pull never -T \
  --publish 127.0.0.1::8080 backend 2>> "$work/deploy.log")
candidate_address=$(docker port "$candidate" 8080/tcp)
[[ "$candidate_address" =~ ^127\.0\.0\.1:[0-9]+$ ]]
if ! wait_backend "$candidate_address"; then
  docker logs --tail 120 "$candidate" >> "$work/deploy.log" 2>&1
  exit 1
fi
docker rm -f "$candidate" >> "$work/deploy.log" 2>&1
candidate=
echo 'Candidate started against the existing demo schema.'

stage=prepare-frontend
archive_container=$(docker create "$frontend_image" /unused)
docker cp "$archive_container:/frontend.tar.gz" "$work/frontend.tar.gz"
docker rm "$archive_container" >> "$work/deploy.log" 2>&1
archive_container=
mkdir "$work/next-frontend"
tar -xzf "$work/frontend.tar.gz" --no-same-owner -C "$work/next-frontend"
[[ -s "$work/next-frontend/index.html" ]]
chmod -R a+rX "$work/next-frontend"

# Vite emits an entry page and content-hashed assets. Stage them before switching
# the entry page, without overwriting any file still used by an open browser.
python3 - "$work/next-frontend" "$web_root" <<'PY'
import filecmp
import os
from pathlib import Path
import sys

source, live = map(Path, sys.argv[1:])
os.umask(0o022)  # Nginx needs to traverse newly added asset directories.
entries = {p.name for p in source.iterdir()}
if not {"index.html", "assets"} <= entries <= {"index.html", "assets", "favicon.svg", "fonts"}:
    sys.exit("Unexpected frontend layout")
if any(p.is_symlink() for p in source.rglob("*")) or not (source / "assets").is_dir():
    sys.exit("Invalid frontend entry")
if "fonts" in entries:
    fonts = source / "fonts"
    if not fonts.is_dir() or (live / "fonts").is_symlink():
        sys.exit("Invalid fonts directory")
    for font in fonts.iterdir():
        if font.name.startswith(".") or font.suffix not in {".woff2", ".txt"} or not font.is_file():
            sys.exit("Unexpected font file")
for item in (source / "assets").rglob("*"):
    if not item.is_file():
        continue
    dest = live / item.relative_to(source)
    dest.parent.mkdir(parents=True, exist_ok=True)
    if dest.is_symlink() or item.is_symlink():
        sys.exit("Unexpected asset symlink")
    if dest.exists():
        if not filecmp.cmp(item, dest, shallow=False):
            sys.exit("Existing asset has different contents")
    else:
        os.link(item, dest)
PY

# Older releases have no public files. Validate fixed paths before switching either component.
for file in "$work/next-frontend/favicon.svg" "$work/next-frontend/fonts/"*; do
  [[ -e "$file" ]] || continue
  path=${file#"$work/next-frontend/"}
  [[ -f "$file" && -s "$file" && ! -L "$web_root/$path" && ! -d "$web_root/$path" ]]
  public_files+=("$path")
done

stage=switch-backend
backend_switched=true
docker compose -f compose.yaml -f "$override" up -d --no-deps --pull never backend >> "$work/deploy.log" 2>&1
if ! wait_backend 127.0.0.1:8080; then
  docker compose logs --no-color --tail 120 backend >> "$work/deploy.log" 2>&1
  exit 1
fi

stage=switch-frontend
cp -al "$web_root" "$work/frontend-snapshot"
mv -T "$work/frontend-snapshot" "$work/previous-frontend"
if [[ -d "$work/next-frontend/fonts" ]]; then
  mkdir -p -m 755 "$web_root/fonts"
fi
for path in "${public_files[@]}"; do
  mv -Tf "$work/next-frontend/$path" "$web_root/$path"
done
mv -Tf "$work/next-frontend/index.html" "$web_root/index.html"

stage=verify-https
[[ $(docker inspect --format '{{.Config.Image}}' "$(docker compose ps -q backend)") == "$backend_image" ]]
if ! verify_demo_https "$origin" --connect-to '::127.0.0.1:' >> "$work/deploy.log" 2>&1; then
  exit 1
fi
if [[ "$mode" == test-rollback ]]; then
  stage=controlled-rollback-test
  exit 1
fi
echo 'DEPLOY_RESULT=deployed'
