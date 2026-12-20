#!/usr/bin/env python3
import http.client
import json
import os
from pathlib import Path
import sys
import tempfile
import threading
import time
import types
import unittest
from unittest.mock import patch
import uuid

REPO = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(REPO / "backend/core"))

from novacode_core.cli_manager import CliManager, CATALOG, acquire_lock, release_lock, write_object
from novacode_core.service import SwitchService
from novacode_core.web import create_server


class CliManagerTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.home = Path(self.temp.name)
        self.manager = CliManager(self.home, {"PATH": os.environ.get("PATH", ""), "API_KEY": "private-key-example"})
        self.manager.install_supported = True
        self.version = "1.2.3"
        self.commands = []
        self.block = None
        self.failure = False
        self.entered = threading.Event()
        self.manager._metadata = lambda package: {"version": self.version, "nodeRequired": ">=20", "checkedAt": time.time()}
        def fake_run(manager, job, args, env=None, timeout=900):
            self.commands.append((args, env))
            if "install" in args and "--prefix" in args:
                self.entered.set()
                if self.block:
                    self.block.wait(5)
                if self.failure:
                    raise ValueError("fixture installation failure")
                stage = Path(args[args.index("--prefix") + 1])
                row = manager._entry(job["cli"])
                manifest = stage / "lib/node_modules" / row[3] / "package.json"
                write_object(manifest, {"version": self.version})
                executable = stage / "bin" / row[2]
                executable.parent.mkdir(parents=True, exist_ok=True)
                target = manifest.parent / "bin" / (row[2] + ".js") if os.name == "posix" else executable
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_text("#!/bin/sh\nprintf 'fixture 1.2.3\\n'\n", "utf-8")
                target.chmod(0o700)
                if target != executable:
                    executable.symlink_to(os.path.relpath(target, executable.parent))
            manager._log(job, "fixture command output\n")
            return "v" + self.version
        self.manager._run = types.MethodType(fake_run, self.manager)
        self.which = patch("novacode_core.cli_manager.shutil.which", side_effect=lambda binary, path=None: "fixture-" + binary if binary in ("node", "npm", "bash") else None)
        self.which.start()

    def tearDown(self):
        if self.block:
            self.block.set()
        if self.manager.thread:
            self.manager.thread.join(5)
        self.which.stop()
        self.temp.cleanup()

    def operation(self, action="install", cli="codex", request_id=None):
        return {"cli": cli, "action": action, "requestId": request_id or uuid.uuid4().hex}

    def run_job(self, action="install", cli="codex"):
        request = self.operation(action, cli)
        self.manager.start(request)
        self.manager.thread.join(5)
        self.assertFalse(self.manager.thread.is_alive())
        return next(row for row in self.manager.view()["jobs"] if row["id"] == request["requestId"])

    def row(self, cli="codex"):
        return next(row for row in self.manager.view()["clis"] if row["id"] == cli)

    def test_opening_only_discovers_and_does_not_fetch_or_install(self):
        with patch.object(self.manager, "_metadata", side_effect=AssertionError("network during read")):
            view = self.manager.dispatch("GET", "/switch/clis", {})
        self.assertEqual(len(CATALOG), len(view["clis"]))
        self.assertEqual([], view["jobs"])
        self.assertEqual([], self.commands)
        self.assertFalse(view["busy"])

    def test_npm_install_uses_pinned_official_source_and_private_prefix(self):
        job = self.run_job()
        self.assertEqual("succeeded", job["status"])
        args = next(args for args, _ in self.commands if "--prefix" in args)
        self.assertEqual("@openai/codex@1.2.3", args[-1])
        self.assertIn("--engine-strict", args)
        self.assertIn("https://registry.npmjs.org", args)
        self.assertTrue(Path(args[args.index("--prefix") + 1]).is_relative_to(self.manager.root))
        self.assertTrue(self.row()["managed"])
        self.assertTrue(self.row()["healthy"])
        self.assertEqual("1.2.3", self.row()["version"])

    def test_failed_upgrade_preserves_previous_version_and_launcher(self):
        self.run_job()
        launcher = (self.manager.bin / "codex").read_bytes()
        self.version = "2.0.0"
        self.failure = True
        job = self.run_job("upgrade")
        self.assertEqual("failed", job["status"])
        self.assertEqual("1.2.3", self.row()["version"])
        self.assertEqual(launcher, (self.manager.bin / "codex").read_bytes())
        self.assertFalse(list((self.manager.root / "codex").glob("stage-*")))

    def test_successful_upgrade_replaces_version_after_validation(self):
        self.run_job()
        self.version = "2.0.0"
        self.assertEqual("succeeded", self.run_job("upgrade")["status"])
        self.assertEqual("2.0.0", self.row()["version"])
        self.assertFalse((self.manager.root / "codex/previous").exists())

    def test_failure_after_relocation_restores_previous_install(self):
        self.run_job()
        self.version = "2.0.0"
        original = self.manager._run
        def relocation_run(manager, job, args, env=None, timeout=900):
            if args[0] == str(manager.root / "codex/current/bin/codex"):
                raise ValueError("relocated executable failed")
            return original(job, args, env, timeout)
        self.manager._run = types.MethodType(relocation_run, self.manager)
        job = self.run_job("upgrade")
        self.assertEqual("failed", job["status"])
        self.assertEqual("1.2.3", self.row()["version"])
        self.assertTrue(self.row()["healthy"])

    def test_uninstall_preserves_credentials_config_workspace_and_external_program(self):
        paths = [self.home / ".codex/auth.json", self.home / ".codex/config.toml", self.home / "workspace/code.py", self.home / "external/codex"]
        for path in paths:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text("preserve", "utf-8")
        self.run_job()
        self.assertEqual("succeeded", self.run_job("uninstall")["status"])
        self.assertFalse(self.row()["managed"])
        self.assertFalse((self.manager.bin / "codex").exists())
        for path in paths:
            self.assertEqual("preserve", path.read_text("utf-8"))

    def test_external_install_cannot_be_uninstalled_or_upgraded(self):
        with patch("novacode_core.cli_manager.shutil.which", return_value=str(self.home / "external/codex")):
            self.assertTrue(self.row()["installed"])
            for action in ("uninstall", "upgrade"):
                with self.assertRaisesRegex(ValueError, "Only NovaCode-managed"):
                    self.manager.start(self.operation(action))
        self.assertEqual([], self.manager.view()["jobs"])

    def test_replaced_launcher_is_never_deleted(self):
        self.run_job()
        launcher = self.manager.bin / "codex"
        launcher.unlink()
        launcher.write_text("external replacement", "utf-8")
        with self.assertRaisesRegex(ValueError, "launcher was replaced"):
            self.manager.start(self.operation("uninstall"))
        self.assertEqual("external replacement", launcher.read_text("utf-8"))
        self.assertFalse(self.row()["healthy"])

    def test_unowned_install_directory_is_not_overwritten(self):
        path = self.manager.root / "codex/keep"
        path.parent.mkdir()
        path.write_text("external", "utf-8")
        self.assertEqual("failed", self.run_job()["status"])
        self.assertEqual("external", path.read_text("utf-8"))

    def test_unsupported_ids_commands_and_request_ids_are_rejected(self):
        for value in ({"cli": "../../outside", "action": "install", "requestId": uuid.uuid4().hex},
                      {"cli": "codex", "action": "rm -rf", "requestId": uuid.uuid4().hex},
                      {"cli": "codex", "action": "install", "requestId": "../outside"}):
            with self.assertRaises(ValueError):
                self.manager.start(value)
        self.assertEqual([], self.commands)

    def test_same_request_is_idempotent_and_different_operation_conflicts(self):
        request = self.operation()
        self.manager.start(request)
        self.manager.thread.join(5)
        before = len(self.commands)
        self.manager.start(request)
        self.assertEqual(before, len(self.commands))
        with self.assertRaisesRegex(ValueError, "another operation"):
            self.manager.start(dict(request, action="uninstall"))

    def test_background_operation_does_not_block_configuration_or_allow_second_installer(self):
        self.block = threading.Event()
        self.manager.start(self.operation())
        self.assertTrue(self.entered.wait(5))
        second = CliManager(self.home, {})
        self.assertTrue(second.has_active_jobs())
        self.assertTrue(second.view()["busy"])
        with self.assertRaisesRegex(ValueError, "Another CLI operation"):
            second.start(self.operation("check", "claude"))
        service = SwitchService(self.home, self.home / "config", {})
        self.assertEqual(1, service.dispatch("GET", "/switch/state")["version"])
        self.assertTrue(self.manager.view()["busy"])
        self.block.set()
        self.manager.thread.join(5)
        self.assertFalse(second.has_active_jobs())

    def test_registry_check_is_explicit_and_persisted_without_installation(self):
        self.assertEqual("succeeded", self.run_job("check")["status"])
        self.assertEqual("1.2.3", self.row()["latestVersion"])
        self.assertEqual(">=20", self.row()["nodeRequired"])
        self.assertFalse(self.row()["installed"])
        self.assertEqual([], self.commands)

    def test_network_failure_is_visible_and_does_not_remove_install(self):
        self.run_job()
        self.manager._metadata = lambda package: (_ for _ in ()).throw(OSError("network unavailable"))
        self.assertEqual("failed", self.run_job("check")["status"])
        self.assertEqual("network unavailable", self.row()["checkError"])
        self.assertTrue(self.row()["healthy"])

    def test_recovery_restores_previous_directory_and_marks_running_job_interrupted(self):
        self.run_job()
        directory = self.manager.root / "codex"
        (directory / "current").rename(directory / "previous")
        write_object(directory / "pending.json", {"action": "upgrade"})
        job = {"id": uuid.uuid4().hex, "cli": "codex", "action": "upgrade", "status": "running", "log": ""}
        self.manager._save_job(job)
        recovered = CliManager(self.home, {})
        self.assertEqual("1.2.3", next(row for row in recovered.view()["clis"] if row["id"] == "codex")["version"])
        self.assertEqual("interrupted", next(row for row in recovered.view()["jobs"] if row["id"] == job["id"])["status"])
        self.assertFalse((directory / "pending.json").exists())

    def test_recovery_finishes_interrupted_uninstall(self):
        self.run_job()
        write_object(self.manager.root / "codex/pending.json", {"action": "uninstall"})
        CliManager(self.home, {})
        self.assertFalse((self.manager.bin / "codex").exists())
        self.assertFalse((self.manager.root / "codex").exists())

    def test_missing_launcher_can_be_repaired_by_upgrade(self):
        self.run_job()
        (self.manager.bin / "codex").unlink()
        self.assertFalse(self.row()["healthy"])
        self.assertEqual("succeeded", self.run_job("upgrade")["status"])
        self.assertTrue(self.row()["healthy"])

    def test_native_installers_are_official_and_use_isolated_home(self):
        for cli in ("grok", "antigravity"):
            row = self.manager._entry(cli)
            def native_run(manager, job, args, env=None, timeout=900):
                self.commands.append((args, env))
                if len(args) > 1 and args[1].endswith("install.sh"):
                    stage = Path(args[1]).parent
                    _, executable, _, _ = manager._layout(job["cli"])
                    target = stage / executable.relative_to(manager.root / job["cli"] / "current")
                    target.parent.mkdir(parents=True, exist_ok=True)
                    target.write_text("fixture", "utf-8")
                    target.chmod(0o700)
                return "fixture v1.2.3"
            self.manager._run = types.MethodType(native_run, self.manager)
            with patch.object(self.manager, "_fetch", return_value=b"official installer fixture") as fetch:
                self.assertEqual("succeeded", self.run_job(cli=cli)["status"])
                self.assertIn("https://", fetch.call_args.args[0])
            env = next(env for args, env in reversed(self.commands) if len(args) > 1 and args[1].endswith("install.sh"))
            self.assertTrue(Path(env["HOME"]).is_relative_to(self.manager.root / cli))
            self.assertNotEqual(str(self.home), env["HOME"])
            self.assertEqual("1.2.3", self.row(cli)["version"])

    def test_logs_are_bounded_and_credentials_redacted(self):
        job = {"id": uuid.uuid4().hex, "log": ""}
        self.manager._log(job, "a" * 50000 + "\nAPI_KEY=private-key-example\nhttps://user:password@example.test/path\nAuthorization: Bearer fixture-credential\n")
        self.assertLessEqual(len(job["log"]), 48000)
        self.assertNotIn("private-key-example", job["log"])
        self.assertNotIn("user:password", job["log"])
        self.assertNotIn("fixture-credential", job["log"])

    def test_real_process_logs_and_environment_do_not_expose_provider_credentials(self):
        job = {"id": uuid.uuid4().hex, "log": ""}
        output = CliManager._run(self.manager, job, [sys.executable, "-u", "-c", "import os,sys,time;sys.stdout.write('API_KEY=private-');sys.stdout.flush();time.sleep(.05);print('key-example');print(os.environ.get('API_KEY','absent'))"], timeout=5)
        self.assertIn("absent", output)
        self.assertNotIn("private-key-example", job["log"])
        self.assertIn("[redacted]", job["log"])

    def test_real_process_timeout_is_bounded(self):
        job = {"id": uuid.uuid4().hex, "log": ""}
        start = time.monotonic()
        with self.assertRaises(TimeoutError):
            CliManager._run(self.manager, job, [sys.executable, "-c", "import time;time.sleep(20)"], timeout=.1)
        self.assertLess(time.monotonic() - start, 5)

    def test_metadata_rejects_wrong_package_and_invalid_version(self):
        for metadata in ({"name": "wrong", "version": "1.2.3"}, {"name": "@openai/codex", "version": "latest; echo unsafe"}):
            with patch.object(self.manager, "_fetch", return_value=json.dumps(metadata).encode()):
                with self.assertRaisesRegex(ValueError, "Unexpected npm"):
                    CliManager._metadata(self.manager, "@openai/codex")

    def test_shared_service_routes_cli_calls_before_configuration_lock(self):
        service = SwitchService(self.home, self.home / "config", {})
        service._cli_manager = self.manager
        with patch.object(service.storage, "locked", side_effect=AssertionError("configuration lock acquired")):
            self.assertEqual(len(CATALOG), len(service.dispatch("GET", "/switch/clis")["clis"]))
            with self.assertRaisesRegex(ValueError, "Unknown CLI management"):
                service.dispatch("GET", "/switch/clis/unknown")

    @unittest.skipIf(os.name == "nt", "POSIX symbolic link ownership test")
    def test_symlinked_managed_directory_is_rejected_without_deleting_target(self):
        outside = self.home / "external"
        outside.mkdir()
        (outside / "keep").write_text("keep", "utf-8")
        (self.manager.root / "codex").symlink_to(outside, target_is_directory=True)
        with self.assertRaisesRegex(ValueError, "symbolic links"):
            self.manager.start(self.operation())
        self.assertEqual("keep", (outside / "keep").read_text("utf-8"))

    @unittest.skipIf(os.name == "nt", "POSIX CLI package resolution test")
    def test_managed_launcher_preserves_native_package_discovery(self):
        self.assertEqual("succeeded", self.run_job(cli="dsh")["status"])
        launcher = self.manager.bin / "dsh"
        self.assertTrue(launcher.is_symlink())
        self.assertEqual(self.manager.root / "dsh/current/lib/node_modules/@deepseek-ai/dsh/package.json", launcher.resolve().parent.parent / "package.json")
        self.assertTrue((launcher.resolve().parent.parent / "package.json").is_file())

    def test_http_cli_endpoint_requires_authentication(self):
        service = SwitchService(self.home, self.home / "config", {})
        service._cli_manager = self.manager
        server = create_server(service)
        worker = threading.Thread(target=server.serve_forever, daemon=True)
        worker.start()
        try:
            for authenticated, expected in ((False, 401), (True, 200)):
                connection = http.client.HTTPConnection("127.0.0.1", server.server_address[1], timeout=5)
                connection.request("GET", "/switch/clis", headers={"Authorization": "Bearer " + server.novacode_token} if authenticated else {})
                response = connection.getresponse()
                self.assertEqual(expected, response.status)
                response.read()
                connection.close()
        finally:
            server.shutdown()
            server.server_close()
            worker.join(5)


if __name__ == "__main__":
    unittest.main()
