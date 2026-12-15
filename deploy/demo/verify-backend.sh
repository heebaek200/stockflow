#!/usr/bin/env bash

# Require the same auth response as ALB plus a live DB and Redis check on this container.
wait_backend() {
  local address=$1 mode=${2:-new} code deadline=$((SECONDS + 90))
  local -a probe=(curl -q --silent --noproxy '*' --max-time 3 -o /dev/null -w '%{http_code}')
  while (( SECONDS < deadline )); do
    if code=$("${probe[@]}" "http://$address/api/auth/me") && [[ $code == 401 ]] &&
       code=$("${probe[@]}" "http://$address/internal/deploy/ready"); then
      if [[ $code == 204 ]]; then return 0; fi
      # The pre-#86 rollback image predates the internal endpoint.
      if [[ $mode == previous && $code == 404 ]]; then return 0; fi
    fi
    sleep 2
  done
  return 1
}
