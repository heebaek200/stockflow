"""Gate the demo SSM operations on ALB target health, including rollback."""

import json
import os
from pathlib import Path
import subprocess
import sys
import time


def report(message):
    """Keep addresses and target identifiers out of the Actions summary."""
    print(message, flush=True)
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as summary:
        print(message, file=summary)


def elb(action, *args):
    """Run an ELBv2 command without printing the resource ARNs."""
    result = subprocess.run(
        ["aws", "elbv2", action, *args, "--output", "json",
         "--cli-connect-timeout", "5", "--cli-read-timeout", "10"],
        capture_output=True, text=True, timeout=50, check=False,
    )
    if result.returncode:
        raise RuntimeError(f"ALB {action} failed. Check target state and deployment permissions.")
    return json.loads(result.stdout or "{}")


def run_b(action):
    """Distinguish a confirmed B rollback from an unresolved SSM invocation."""
    marker = Path(os.environ["RUNNER_TEMP"]) / "stockflow-b-result"
    marker.unlink(missing_ok=True)
    process = subprocess.run(["bash", "deploy/demo/run-b-command.sh", action], check=False)
    if not process.returncode:
        return "applied" if action == "apply" else "restored"
    return marker.read_text().strip() if marker.exists() else "unknown"


class PeerUnavailable(RuntimeError):
    """The other server cannot safely take over new traffic."""


class Rollout:
    """Allow at most one expected target out of service at a time."""

    def __init__(self):
        self.ids = {"A": os.environ["DEMO_INSTANCE_ID"], "B": os.environ["B_INSTANCE_ID"]}
        groups = elb("describe-target-groups", "--names", "stockflow-demo-api-tg")["TargetGroups"]
        group, = groups
        if (group["TargetType"], group["Protocol"], group["Port"], group["HealthCheckPath"],
                group["Matcher"]["HttpCode"]) != ("instance", "HTTP", 8080, "/api/auth/me", "401"):
            raise RuntimeError("Unexpected target group or health check settings.")
        self.group = ("--target-group-arn", group["TargetGroupArn"])

    def states(self):
        """Read the whole group so an extra target or a different port stops the rollout."""
        rows = elb("describe-target-health", *self.group)["TargetHealthDescriptions"]
        states = {}
        labels = {value: key for key, value in self.ids.items()}
        for row in rows:
            target = row["Target"]
            label = labels.get(target["Id"])
            if not label or label in states or target["Port"] != 8080:
                raise RuntimeError("Unexpected target membership. Check the demo group.")
            states[label] = row["TargetHealth"]["State"]
        return states

    def change(self, host, action):
        """Change membership only for the requested instance and port."""
        report(f"{host}: {action}")
        elb(action, *self.group, "--targets", f"Id={self.ids[host]},Port=8080")

    def checked_state(self, host):
        """Never continue a drain or switch with an unhealthy serving peer."""
        peer = "B" if host == "A" else "A"
        states = self.states()
        if states.get(peer) != "healthy":
            raise PeerUnavailable(f"{peer} is not healthy. Stopped before further changes.")
        return states.get(host)

    def wait(self, host, expected, seconds):
        """Poll until the target disappears after draining or passes ALB checks."""
        deadline = time.monotonic() + seconds
        while True:
            # Removing capacity requires a healthy peer. Adding it must still
            # complete if the peer fails, especially when recovering A.
            state = self.checked_state(host) if expected is None else self.states().get(host)
            if state == expected:
                report(f"{host}: {state or 'drain complete'}")
                return
            if time.monotonic() >= deadline:
                raise TimeoutError(f"{host}: ALB wait expired ({state or 'absent'}).")
            time.sleep(5)

    def drain(self, host, recovery=False):
        """Wait for completed deregistration before SSM may replace a container."""
        state = self.checked_state(host)
        if not recovery and state != "healthy":
            raise RuntimeError(f"{host}: both targets must be healthy before deployment.")
        try:
            self.change(host, "deregister-targets")
            self.wait(host, None, 390)
        except (RuntimeError, TimeoutError, subprocess.TimeoutExpired):
            # A normal drain precedes SSM. The unchanged release can still serve
            # if its peer fails while draining. Never reattach a failed candidate.
            if not recovery:
                self.join(host)
            raise

    def join(self, host):
        """Return a verified local release to the load balancer."""
        self.change(host, "register-targets")
        self.wait(host, "healthy", 240)

    def restore_b(self):
        """Revert B only after A has proven it can serve the previous version."""
        self.drain("B", recovery=True)
        if run_b("restore") != "restored":
            raise RuntimeError("B recovery unconfirmed. Leave B detached and check SSM.")
        self.join("B")

    def prepare(self):
        """Deploy B first and leave A untouched if B fails."""
        self.drain("B")
        result = run_b("apply")
        if result != "applied":
            if result in ("before-switch", "restored"):
                self.join("B")
            raise RuntimeError(f"B: {result}. A deployment stopped. Check B membership.")
        try:
            self.join("B")
        except TimeoutError:
            report("B failed ALB health checks. Restoring B before stopping.")
            self.restore_b()
            raise

    def drain_a(self):
        """B may have failed after passing initial health or while A was draining."""
        try:
            self.drain("A")
        except PeerUnavailable:
            # A has not received its SSM command. Require confirmed old capacity
            # before touching B even if the failure preceded deregistration.
            if self.states().get("A") == "healthy":
                self.restore_b()
            raise

    def finish(self, result):
        """Restore B only when A is confirmed to be back on its original release."""
        if result not in ("deployed", "rolled-back", "before-switch"):
            raise RuntimeError("A state unconfirmed. Keep B serving and check SSM before recovery.")
        try:
            self.join("A")
        except TimeoutError:
            self.drain("A", recovery=True)
            raise RuntimeError("A failed ALB health. A detached, B still serving. Recover A manually.")
        if result != "deployed":
            self.restore_b()
        elif self.checked_state("A") != "healthy":
            raise RuntimeError("Both targets must be healthy to complete the deployment.")


if __name__ == "__main__":
    try:
        if sys.argv[1] == "prepare":
            Rollout().prepare()
        elif sys.argv[1] == "drain-a":
            Rollout().drain_a()
        elif sys.argv[1] == "finish":
            Rollout().finish(os.environ["RELEASE_RESULT"])
        else:
            raise SystemExit("Expected prepare, drain-a or finish")
    except (RuntimeError, TimeoutError, subprocess.TimeoutExpired) as error:
        report("ALB operation timed out. Check target membership." if isinstance(
            error, subprocess.TimeoutExpired) else str(error))
        raise SystemExit(1)
