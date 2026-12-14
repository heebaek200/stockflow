#!/usr/bin/env bash
# Apply the backend digest on B or restore this run's previous digest.
set -euo pipefail
umask 077
action=$1
digest=$2
release=$3
[[ "$action" == apply || "$action" == restore ]]
[[ "$digest" =~ ^sha256:[0-9a-f]{64}$ && "$release" =~ ^[0-9]+-[0-9]+$ ]]
cd /etc/stockflow/backend-b
exec 9>/var/lock/stockflow-demo-deploy.lock
flock -n 9 || { echo 'B deployment lock is busy'; exit 1; }

state=".release-$release"
if [[ "$action" == apply ]]; then
  mkdir "$state"
else
  test -s "$state/previous"
fi
# Keep Docker progress out of the size-limited SSM result.
exec 2>> "$state/deploy.log"
stage=baseline
candidate=
work=$(mktemp -d)

# Read the live image, including any override from an earlier deployment.
current_image() {
  docker inspect --format '{{.Config.Image}}' "$(docker compose ps -q backend)"
}

# Check both the temporary candidate and the service through their own loopback ports.
wait_backend() {
  local address=$1 deadline=$((SECONDS + 90))
  while (( SECONDS < deadline )); do
    if [[ $(curl -s -o /dev/null -w '%{http_code}' --max-time 2 "http://$address/api/auth/me") == 401 ]]; then
      return 0
    fi
    sleep 2
  done
  return 1
}

# Prepare the next image without changing the running Compose project.
write_override() {
  printf 'services:\n  backend:\n    image: "%s"\n' "$1" > "$state/override.tmp"
}

# Persist the selected digest across ordinary Compose restarts.
switch_backend() {
  mv -f "$state/override.tmp" compose.override.yaml || return 1
  docker compose up -d --no-deps --pull never backend >&2 || return 1
  wait_backend 127.0.0.1:8080 && [[ "$(current_image)" == "$1" ]]
}

# Keep a failed promotion failed even when the old version is healthy again.
finish() {
  local status=$?
  trap - EXIT INT TERM
  set +e
  if [[ -n "$candidate" ]]; then docker rm -f "$candidate" >&2; fi
  rm -rf -- "$work"
  if (( status != 0 )); then
    printf 'B_DEPLOY_FAILED_STAGE=%s\n' "$stage"
    if [[ "$stage" == switch-backend ]]; then
      if write_override "$previous" && switch_backend "$previous"; then
        echo 'B_DEPLOY_RESULT=restored'
      else
        echo 'B_DEPLOY_RESULT=restore-failed'
      fi
    elif [[ "$stage" == restore-backend ]]; then
      echo 'B_DEPLOY_RESULT=restore-failed'
    else
      echo 'B_DEPLOY_RESULT=before-switch'
    fi
  fi
  exit "$status"
}
trap finish EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

if [[ "$action" == apply ]]; then
  previous=$(current_image)
  [[ "$previous" =~ ^[0-9]{12}\.dkr\.ecr\.ap-southeast-2\.amazonaws\.com/stockflow-demo@sha256:[0-9a-f]{64}$ ]]
  target="${previous%@*}@$digest"
  printf '%s\n' "$previous" > "$state/previous"
  # Manual recovery must not overwrite a different release that went live later.
  printf '%s\n' "$target" > "$state/target"
  stage=pull-image
  export PATH="$PATH:/snap/bin"
  aws ecr get-login-password --region ap-southeast-2 |
    docker --config "$work" login --username AWS --password-stdin "${previous%%/*}" >&2
  docker --config "$work" pull "$target" >&2

  stage=verify-schema-and-startup
  write_override "$target"
  candidate=$(docker compose -f compose.yaml -f "$state/override.tmp" run -d --no-deps --pull never -T \
    --publish 127.0.0.1::8080 backend)
  address=$(docker port "$candidate" 8080/tcp)
  [[ "$address" =~ ^127\.0\.0\.1:[0-9]+$ ]]
  if ! wait_backend "$address"; then
    docker logs --tail 120 "$candidate" >&2
    exit 1
  fi
  docker rm -f "$candidate" >&2
  candidate=

  stage=switch-backend
  switch_backend "$target"
  echo 'B_DEPLOY_RESULT=applied'
else
  previous=$(cat "$state/previous")
  [[ "$(current_image)" == "${previous%@*}@$digest" ]]
  stage=restore-backend
  write_override "$previous"
  switch_backend "$previous"
  echo 'B_DEPLOY_RESULT=restored'
fi
