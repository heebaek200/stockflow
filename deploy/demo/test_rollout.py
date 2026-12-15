"""Exercise the runner's target transitions without AWS credentials or network access."""

import unittest
from unittest.mock import patch

import rollout


class RolloutTests(unittest.TestCase):
    def setUp(self):
        self.targets = {"A": "healthy", "B": "healthy"}
        self.events = []
        self.bad = set()
        self.clock = 0
        self.apply = "applied"
        self.restore = "restored"
        for mock in (
            patch.dict(rollout.os.environ, DEMO_INSTANCE_ID="A", B_INSTANCE_ID="B"),
            patch.object(rollout, "elb", self.aws),
            patch.object(rollout, "run_b", self.ssm),
            patch.object(rollout, "report"),
            patch.object(rollout.time, "monotonic", lambda: self.clock),
            patch.object(rollout.time, "sleep", self.tick),
        ):
            mock.start()
            self.addCleanup(mock.stop)
        self.flow = rollout.Rollout()

    def tick(self, seconds):
        self.clock += seconds
        for host, state in list(self.targets.items()):
            if state == "draining":
                del self.targets[host]
            elif state == "initial":
                self.targets[host] = "unhealthy" if host in self.bad else "healthy"

    def aws(self, action, *args):
        if action == "describe-target-groups":
            return {"TargetGroups": [dict(TargetGroupArn="tg", TargetType="instance",
                                         Protocol="HTTP", Port=8080, HealthCheckPath="/api/auth/me",
                                         Matcher={"HttpCode": "401"})]}
        self.assertEqual(args[:2], ("--target-group-arn", "tg"))
        if action == "describe-target-health":
            return {"TargetHealthDescriptions": [
                {"Target": {"Id": host, "Port": 8080}, "TargetHealth": {"State": state}}
                for host, state in self.targets.items()]}
        host = args[-1][3]
        self.assertEqual(args[2:], ("--targets", f"Id={host},Port=8080"))
        if action == "register-targets":
            self.events.append("join " + host)
            self.targets[host] = "initial"
        else:
            self.assertEqual(action, "deregister-targets")
            self.assertEqual(self.targets["B" if host == "A" else "A"], "healthy")
            self.events.append("drain " + host)
            self.targets[host] = "draining"

    def ssm(self, action):
        self.assertEqual(self.targets, {"A": "healthy"})
        self.events.append(action)
        if action == "restore":
            self.bad.discard("B")
            return self.restore
        return self.apply

    def test_b_returns_before_a_drains(self):
        self.flow.prepare()
        self.flow.drain_a()
        self.assertEqual(self.targets, {"B": "healthy"})
        self.flow.finish("deployed")
        self.assertEqual(self.events, ["drain B", "apply", "join B", "drain A", "join A"])
        self.assertEqual(self.targets, {"A": "healthy", "B": "healthy"})

    def test_failed_first_health_check_restores_b_and_never_drains_a(self):
        self.bad.add("B")
        with self.assertRaises(TimeoutError):
            self.flow.prepare()
        self.assertEqual(self.events, ["drain B", "apply", "join B", "drain B", "restore", "join B"])
        self.assertEqual(self.targets, {"A": "healthy", "B": "healthy"})

    def test_rollback_returns_a_before_restoring_b(self):
        self.flow.prepare()
        self.flow.drain_a()
        self.flow.finish("rolled-back")
        self.assertEqual(self.events[-4:], ["join A", "drain B", "restore", "join B"])

    def test_b_fails_before_a_drain_after_credential_refresh(self):
        self.flow.prepare()
        self.targets["B"] = "unhealthy"
        with self.assertRaises(rollout.PeerUnavailable):
            self.flow.drain_a()
        self.assertNotIn("drain A", self.events)
        self.assertEqual(self.events[-3:], ["drain B", "restore", "join B"])
        self.assertEqual(self.targets, {"A": "healthy", "B": "healthy"})

    def test_b_fails_during_drain_a_must_be_healthy_before_b_restore(self):
        self.flow.prepare()

        def fail_b(seconds):
            self.tick(seconds)
            if self.events[-1] == "drain A":
                self.targets["B"] = "unhealthy"

        with patch.object(rollout.time, "sleep", fail_b):
            with self.assertRaises(rollout.PeerUnavailable):
                self.flow.drain_a()
        self.assertEqual(self.events[-5:], ["drain A", "join A", "drain B", "restore", "join B"])
        self.assertEqual(self.targets, {"A": "healthy", "B": "healthy"})

    def test_failed_b_does_not_block_confirmed_a_rollback(self):
        self.flow.prepare()
        self.flow.drain_a()
        self.targets["B"] = "unhealthy"
        self.flow.finish("rolled-back")
        self.assertEqual(self.targets, {"A": "healthy", "B": "healthy"})
        self.assertEqual(self.events[-4:], ["join A", "drain B", "restore", "join B"])

    def test_b_fails_while_a_is_promoted_keeps_new_a_online(self):
        self.flow.prepare()
        self.flow.drain_a()
        self.targets["B"] = "unhealthy"
        with self.assertRaises(rollout.PeerUnavailable):
            self.flow.finish("deployed")
        self.assertEqual(self.targets["A"], "healthy")
        self.assertNotIn("restore", self.events)

    def test_both_unhealthy_never_drain_the_recovering_a(self):
        self.flow.prepare()
        self.flow.drain_a()
        self.targets["B"] = "unhealthy"
        self.bad.add("A")
        with self.assertRaises(rollout.PeerUnavailable):
            self.flow.finish("before-switch")
        self.assertEqual(self.events[-1], "join A")
        self.assertNotIn("restore", self.events)

    def test_unconfirmed_a_leaves_b_serving(self):
        self.flow.prepare()
        self.flow.drain_a()
        with self.assertRaises(RuntimeError):
            self.flow.finish("")
        self.assertEqual(self.targets, {"B": "healthy"})

    def test_unhealthy_a_is_isolated(self):
        self.flow.prepare()
        self.flow.drain_a()
        self.bad.add("A")
        with self.assertRaises(RuntimeError):
            self.flow.finish("deployed")
        self.assertEqual(self.targets, {"B": "healthy"})
        self.assertNotIn("restore", self.events)

    def test_uncertain_b_stays_detached(self):
        self.apply = "unknown"
        with self.assertRaises(RuntimeError):
            self.flow.prepare()
        self.assertEqual(self.targets, {"A": "healthy"})

    def test_local_restore_rejoins_old_b_and_stops(self):
        self.apply = "restored"
        with self.assertRaises(RuntimeError):
            self.flow.prepare()
        self.assertEqual(self.targets, {"A": "healthy", "B": "healthy"})

    def test_unhealthy_peer_blocks_the_first_change(self):
        self.targets["A"] = "unhealthy"
        with self.assertRaises(RuntimeError):
            self.flow.prepare()
        self.assertFalse(self.events)

    def test_peer_failure_during_drain_returns_the_unchanged_target(self):
        with patch.object(self.flow, "wait", side_effect=RuntimeError("A failed")):
            with self.assertRaises(RuntimeError):
                self.flow.prepare()
        self.assertEqual(self.events, ["drain B", "join B"])

    def test_failed_candidate_is_not_reattached_if_recovery_drain_fails(self):
        with patch.object(self.flow, "wait", side_effect=TimeoutError()):
            with self.assertRaises(TimeoutError):
                self.flow.restore_b()
        self.assertEqual(self.events, ["drain B"])

    def test_unexpected_target_blocks_the_first_change(self):
        self.targets["C"] = "healthy"
        with self.assertRaises(RuntimeError):
            self.flow.prepare()
        self.assertFalse(self.events)

    def test_restore_failure_does_not_rejoin_b(self):
        self.flow.prepare()
        self.flow.drain_a()
        self.restore = "restore-failed"
        with self.assertRaises(RuntimeError):
            self.flow.finish("before-switch")
        self.assertEqual(self.targets, {"A": "healthy"})


if __name__ == "__main__":
    unittest.main()
