import json
from pathlib import Path
import tempfile
import types
import unittest
from unittest.mock import patch


ROOT = Path(__file__).resolve().parents[3]


class CodexIdleRecoveryTest(unittest.TestCase):
    def setUp(self):
        source = (ROOT / "apps/android/app/src/main/java/com/novacode/ai/runtime/RuntimeScripts.kt").read_text("utf-8")
        helpers = source.split('val daemonIdleHelpers = """', 1)[1].split('""".trimIndent()', 1)[0]
        script = source.split('val codexIdleStop = """', 1)[1].split('""".trimIndent()', 1)[0]
        script = script.replace("$daemonIdleHelpers", helpers)
        self.ns = {"__name__": "codex_idle_fixture"}
        with patch.dict("sys.modules", {"fcntl": types.SimpleNamespace(flock=lambda *args: None, LOCK_EX=1)}):
            exec(compile(script, "codex-idle-stop.py", "exec"), self.ns)
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.base = Path(self.temp.name)
        self.url = "ws://127.0.0.1:12345"
        (self.base / "codex.json").write_text(json.dumps({"pid": 1234, "stamp": "42", "url": self.url}))
        self.ns["open_reg"] = lambda path, flags, mode=0o600: self.ns["os"].open(str(path), flags, mode)
        self.ns["read_stamp"] = lambda pid: "42"
        self.ns["read_command"] = lambda pid: ["codex", "app-server", self.url, str(self.base / "capability-token")]
        self.ns["has_established_clients"] = lambda port: False
        self.ns["non_mcp_background_child_alive"] = lambda pid: False
        self.signals = []
        for owner, key, value in (
            (self.ns["os"], "pidfd_open", lambda *args: 123),
            (self.ns["os"], "close", lambda fd: None),
            (self.ns["os"], "getpgid", lambda pid: 1),
            (self.ns["signal"], "pidfd_send_signal", lambda fd, sig: self.signals.append(sig)),
            (self.ns["signal"], "SIGKILL", 9),
        ):
            mocked = patch.object(owner, key, value, create=True)
            mocked.start()
            self.addCleanup(mocked.stop)

    def stop(self, readiness):
        with patch.object(self.ns["select"], "select", side_effect=[([123] if ready else [], [], []) for ready in readiness]):
            return self.ns["stop_one"](self.base, "codex.json", "codex.lock")

    def test_graceful_exit_does_not_escalate(self):
        self.assertEqual(self.stop([True]), {"stopped": True})
        self.assertEqual(self.signals, [self.ns["signal"].SIGTERM])

    def test_stalled_idle_owner_is_reaped_before_replacement(self):
        self.assertEqual(self.stop([False, True]), {"stopped": True})
        self.assertEqual(self.signals, [self.ns["signal"].SIGTERM, 9])

    def test_shutdown_timeout_is_not_reported_as_stopped(self):
        self.assertEqual(self.stop([False, False]), {"busy": "shutdown_pending"})

    def test_client_attaching_during_shutdown_prevents_escalation(self):
        checks = iter([False, False, True])
        self.ns["has_established_clients"] = lambda port: next(checks)
        self.assertEqual(self.stop([False]), {"busy": "attached"})
        self.assertEqual(self.signals, [self.ns["signal"].SIGTERM])

    def test_background_child_appearing_during_shutdown_prevents_escalation(self):
        checks = iter([False, False, True])
        self.ns["non_mcp_background_child_alive"] = lambda pid: next(checks)
        self.assertEqual(self.stop([False]), {"busy": "background_child"})
        self.assertEqual(self.signals, [self.ns["signal"].SIGTERM])

    def test_changed_process_identity_prevents_escalation(self):
        stamps = iter(["42", "42", "43"])
        self.ns["read_stamp"] = lambda pid: next(stamps)
        self.assertEqual(self.stop([False]), {"alreadyExited": True})
        self.assertEqual(self.signals, [self.ns["signal"].SIGTERM])


if __name__ == "__main__":
    unittest.main()
