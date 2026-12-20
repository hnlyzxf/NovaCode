import base64
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import threading
import unittest
from unittest.mock import patch

REPO = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(REPO / "backend/core"))
from novacode_core.models import discover_models
from novacode_core.service import SwitchService


class ModelTest(unittest.TestCase):
    def setUp(self):
        self.requests = []
        self.responses = {}
        parent = self
        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *args):
                pass
            def do_GET(self):
                parent.requests.append((self.path, dict(self.headers)))
                code, value = parent.responses.get(self.path, (404, {"error": "not found"}))
                self.send_response(code)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                self.wfile.write(json.dumps(value).encode())
        self.server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)
        self.thread.start()
        self.base = "http://127.0.0.1:" + str(self.server.server_port)

    def tearDown(self):
        self.server.shutdown()
        self.server.server_close()
        self.thread.join()

    def test_openai_version_prefix_and_duplicate_models(self):
        self.responses["/v1/models"] = (200, {"data": [{"id": "b"}, {"id": "a"}, {"id": "b"}]})
        result = discover_models({"cli": "codex", "baseUrl": self.base + "/v1", "apiKey": "secret-key"})
        self.assertEqual([row["id"] for row in result["models"]], ["a", "b"])
        self.assertEqual(self.requests[0][1]["Authorization"], "Bearer secret-key")

    def test_anthropic_pages_use_header_authentication(self):
        self.responses["/v1/models?limit=1000"] = (200, {"data": [{"id": "first"}], "has_more": True, "last_id": "first"})
        self.responses["/v1/models?limit=1000&after_id=first"] = (200, {"data": [{"id": "second"}], "has_more": False})
        result = discover_models({"cli": "claude", "baseUrl": self.base, "apiKey": "secret-key"})
        self.assertEqual(len(result["models"]), 2)
        self.assertEqual(self.requests[0][1]["X-Api-Key"], "secret-key")
        self.assertEqual(self.requests[0][1]["Anthropic-Version"], "2023-06-01")

    def test_gemini_pages_and_model_prefix(self):
        self.responses["/v1beta/models?pageSize=1000"] = (200, {"models": [{"name": "models/alpha", "displayName": "Alpha"}], "nextPageToken": "next"})
        self.responses["/v1beta/models?pageSize=1000&pageToken=next"] = (200, {"models": [{"name": "models/beta"}]})
        result = discover_models({"cli": "gemini", "baseUrl": self.base + "/v1beta", "apiKey": "secret-key"})
        self.assertEqual([row["id"] for row in result["models"]], ["alpha", "beta"])
        self.assertEqual(self.requests[0][1]["X-Goog-Api-Key"], "secret-key")
        self.assertNotIn("secret-key", self.requests[0][0])

    def test_failed_request_does_not_echo_server_secrets(self):
        self.responses["/v1/models"] = (401, {"message": "secret-key"})
        with self.assertRaises(ValueError) as failure:
            discover_models({"cli": "codex", "baseUrl": self.base, "apiKey": "secret-key"})
        self.assertIn("HTTP 401", str(failure.exception))
        self.assertNotIn("secret-key", str(failure.exception))

    def test_saved_key_discovery_does_not_change_provider_or_backup(self):
        self.responses["/v1/models"] = (200, {"data": [{"id": "found"}]})
        with tempfile.TemporaryDirectory() as home:
            service = SwitchService(home, environ={})
            service.dispatch("POST", "/switch/providers/save", {"id": "example", "name": "Example", "cli": "codex", "baseUrl": self.base + "/v1", "apiKey": "secret-key", "model": "old"})
            previous = service.view()
            result = service.dispatch("POST", "/switch/models", {"id": "example", "cli": "codex", "baseUrl": self.base + "/v1"})
            self.assertEqual(result["models"][0]["id"], "found")
            self.assertEqual(service.view(), previous)


class OfficialAndResourcesTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.home = Path(self.temp.name)
        self.service = SwitchService(self.home, environ={})

    def tearDown(self):
        self.temp.cleanup()

    def test_official_claude_preserves_permission_and_clears_custom_auth(self):
        directory = self.home / ".claude"
        directory.mkdir()
        file = directory / "settings.json"
        file.write_text(json.dumps({"permissions": {"allow": ["Read"]}, "env": {"ANTHROPIC_API_KEY": "secret", "ANTHROPIC_BASE_URL": "https://example.test", "EXAMPLE": "keep"}}))
        self.service.prepare_official("claude")
        value = json.loads(file.read_text())
        self.assertEqual(value["permissions"]["allow"], ["Read"])
        self.assertEqual(value["env"], {"EXAMPLE": "keep"})
        self.assertEqual(self.service.view()["providers"][0]["authMode"], "official")

    def test_official_codex_preserves_tokens_mcp_and_other_provider(self):
        directory = self.home / ".codex"
        directory.mkdir()
        config = directory / "config.toml"
        config.write_text('model_provider="novacode"\nmodel="custom"\n[model_providers.novacode]\nname="custom"\n[model_providers.other]\nname="keep"\n[mcp_servers.demo]\ncommand="node"\n')
        auth = directory / "auth.json"
        auth.write_text(json.dumps({"OPENAI_API_KEY": "secret", "tokens": {"access_token": "private-token"}}))
        self.service.prepare_official("codex")
        self.assertEqual(json.loads(auth.read_text()), {"tokens": {"access_token": "private-token"}})
        self.assertIn('[model_providers.other]', config.read_text())
        self.assertIn('[mcp_servers.demo]', config.read_text())
        self.assertNotIn('model_provider=', config.read_text())
        self.assertNotIn('private-token', json.dumps(self.service.accounts.view()))
        self.assertTrue(self.service.accounts.view()["accounts"][0]["credentialsPresent"])

    def test_skill_attachment_install_disable_and_traversal_rejection(self):
        entry = {"id": "skill", "cli": "codex", "kind": "skill", "name": "example", "content": "---\nname: example\ndescription: Example\n---\nBody", "files": {"scripts/run.py": base64.b64encode(b"print('example')\n").decode()}}
        self.service.dispatch("POST", "/switch/resources/save", entry)
        self.service.dispatch("POST", "/switch/resources/toggle", {"id": "skill"})
        file = self.home / ".agents/skills/example/scripts/run.py"
        self.assertEqual(file.read_bytes(), b"print('example')\n")
        self.service.dispatch("POST", "/switch/resources/toggle", {"id": "skill"})
        self.assertFalse(file.exists())
        entry["files"] = {"../escape.py": "YQ=="}
        with self.assertRaises(ValueError):
            self.service.dispatch("POST", "/switch/resources/save", entry)

    def test_stdio_mcp_initialization_runs_real_process(self):
        script = self.home / "mcp.py"
        script.write_text('import json,sys\nr=json.loads(sys.stdin.readline())\nprint(json.dumps({"jsonrpc":"2.0","id":r["id"],"result":{"protocolVersion":"2025-03-26","serverInfo":{"name":"fixture","version":"1"}}}),flush=True)\n')
        self.service.dispatch("POST", "/switch/resources/save", {"id": "mcp", "name": "example", "cli": "claude", "kind": "mcp", "content": json.dumps({"command": sys.executable, "args": [str(script)]})})
        result = self.service.dispatch("POST", "/switch/mcp/test", {"id": "mcp"})
        self.assertTrue(result["connected"])
        self.assertEqual(result["server"], "fixture")

    def test_cancelled_login_blocks_restart_until_worker_finishes(self):
        manager = self.service.accounts
        job = {"status": "running", "_active": True, "log": ""}
        manager.jobs["codex"] = job
        manager.dispatch("POST", "/switch/accounts/cancel", {"cli": "codex"})
        self.assertTrue(manager.has_active_jobs())
        self.assertEqual(job["status"], "cancelled")
        self.assertNotIn("_active", manager.view()["accounts"][0]["job"])
        with patch.object(manager, "_binary", return_value="fixture"):
            with self.assertRaisesRegex(ValueError, "current login"):
                manager.dispatch("POST", "/switch/accounts/login", {"cli": "codex"})
        job["_active"] = False
        self.assertFalse(manager.has_active_jobs())

    def test_provider_keeps_selected_model_discovery_protocol(self):
        entry = {"id": "compatible", "cli": "claude", "name": "Compatible", "baseUrl": "https://example.test/v1", "model": "example", "apiKey": "secret", "protocol": "openai"}
        self.service.dispatch("POST", "/switch/providers/save", entry)
        entry.pop("protocol")
        self.service.dispatch("POST", "/switch/providers/save", entry)
        self.assertEqual(self.service.view()["providers"][0]["protocol"], "openai")

    def test_repository_skill_fetches_real_commit_and_attachments(self):
        from novacode_core.skills import fetch_skill
        source = self.home / "source"
        directory = source / "skills/example"
        directory.mkdir(parents=True)
        (directory / "SKILL.md").write_text("---\nname: example\ndescription: Fixture\n---\nExample")
        (directory / "data.txt").write_bytes(b"first\n")
        subprocess.run(["git", "init", "--quiet", str(source)], check=True)
        subprocess.run(["git", "-C", str(source), "config", "core.autocrlf", "false"], check=True)
        subprocess.run(["git", "-C", str(source), "add", "."], check=True)
        subprocess.run(["git", "-C", str(source), "-c", "user.name=Fixture", "-c", "user.email=fixture@example.test", "commit", "--quiet", "-m", "fixture"], check=True)
        original = subprocess.run
        def command(args, **kwargs):
            args = [str(source) if value == "https://example.test/skills.git" else value for value in args]
            if "checkout" in args:
                args[args.index("checkout"):args.index("checkout")] = ["-c", "core.autocrlf=false"]
            return original(args, **kwargs)
        with patch("novacode_core.skills.subprocess.run", side_effect=command):
            result = fetch_skill({"repository": "https://example.test/skills.git", "path": "skills/example", "ref": "HEAD"}, "codex")
        self.assertEqual(base64.b64decode(result["files"]["data.txt"]), b"first\n")
        self.assertEqual(result["source"]["commit"], subprocess.check_output(["git", "-C", str(source), "rev-parse", "HEAD"]).decode().strip())
