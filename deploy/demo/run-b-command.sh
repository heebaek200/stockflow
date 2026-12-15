#!/usr/bin/env bash
# Submit one B operation and wait for its verified result before advancing the rollout.
set -euo pipefail
action=$1
case "$action" in
  apply) expected=applied ;;
  restore) expected=restored ;;
  *) exit 1 ;;
esac
params="$RUNNER_TEMP/stockflow-b-params.json"
aws_error="$RUNNER_TEMP/stockflow-b-error"
release="$GITHUB_RUN_ID-$GITHUB_RUN_ATTEMPT"
echo "B $action log: /etc/stockflow/backend-b/.release-$release/deploy.log" | tee -a "$GITHUB_STEP_SUMMARY"
jq -n --rawfile ready deploy/demo/verify-backend.sh --rawfile script deploy/demo/deploy-b-backend.sh --arg action "$action" \
  --arg digest "$BACKEND_DIGEST" --arg release "$release" \
  '{commands:["#!/usr/bin/env bash", ("set -- " + ([$action,$digest,$release] | @sh)), $ready, $script], executionTimeout:["480"]}' > "$params"
if ! command_id=$(AWS_MAX_ATTEMPTS=1 aws ssm send-command --document-name AWS-RunShellScript \
  --instance-ids "$B_INSTANCE_ID" --timeout-seconds 60 --parameters "file://$params" \
  --query 'Command.CommandId' --output text 2>"$aws_error") || [[ ! "$command_id" =~ ^[0-9a-f-]{36}$ ]]; then
  echo "B $action submission unconfirmed. Check Systems Manager before retrying." | tee -a "$GITHUB_STEP_SUMMARY"
  exit 1
fi
echo "B $action SSM Command ID: $command_id" | tee -a "$GITHUB_STEP_SUMMARY"
deadline=$((SECONDS + 560))
while (( SECONDS < deadline )); do
  if reply=$(AWS_MAX_ATTEMPTS=1 aws ssm get-command-invocation --command-id "$command_id" --instance-id "$B_INSTANCE_ID" \
    --cli-connect-timeout 5 --cli-read-timeout 8 --output json 2>"$aws_error"); then
    status=$(jq -r .Status <<< "$reply")
    case "$status" in
      Pending|InProgress|Delayed|Cancelling) ;;
      *)
        output=$(jq -r '.StandardOutputContent // ""' <<< "$reply")
        result=$(sed -nE 's/^B_DEPLOY_RESULT=(applied|before-switch|restored|restore-failed)$/\1/p' <<< "$output" | tail -n 1)
        failed_stage=$(sed -nE 's/^B_DEPLOY_FAILED_STAGE=([a-z-]+)$/\1/p' <<< "$output" | tail -n 1)
        jq -c '{Status, StatusDetails, ResponseCode}' <<< "$reply" | tee -a "$GITHUB_STEP_SUMMARY"
        echo "B $action: ${result:-unconfirmed}" | tee -a "$GITHUB_STEP_SUMMARY"
        # Only a terminal, explicit no-switch or rollback result permits re-registration.
        if [[ "$status" == Failed && ( "$result" == before-switch || "$result" == restored ) ]]; then
          printf '%s\n' "$result" > "$RUNNER_TEMP/stockflow-b-result"
        fi
        if [[ -n "$failed_stage" ]]; then
          echo "B failed stage: $failed_stage" | tee -a "$GITHUB_STEP_SUMMARY"
        fi
        [[ "$status" == Success && "$result" == "$expected" && $(jq -r .ResponseCode <<< "$reply") == 0 ]]
        exit 0
        ;;
    esac
  elif ! grep -q InvocationDoesNotExist "$aws_error"; then
    echo 'B status unavailable. Check the SSM command before retrying.' | tee -a "$GITHUB_STEP_SUMMARY"
    exit 1
  fi
  sleep 5
done
echo 'B command timed out. Check the SSM command before retrying.' | tee -a "$GITHUB_STEP_SUMMARY"
exit 1
