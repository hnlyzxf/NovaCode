#!/usr/bin/env python3
import base64
from concurrent.futures import ThreadPoolExecutor
import http.client
import json
from pathlib import Path
import subprocess
import sys
import tarfile
import tempfile
import threading
import tomllib
import unittest
from unittest.mock import patch

REPO = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(REPO / "backend/core"))

from novacode_core.adapters import patch_toml
from novacode_core.service import SwitchService
from novacode_core import storage
from novacode_core.web import create_server


class ConfigurationTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.home = Path(self.temp.name) / "home"
        self.home.mkdir()
        self.service = SwitchService(self.home, self.home / "switch", {})

    def tearDown(self):
        self.temp.cleanup()

    def post(self, path, value=None):
        return self.service.dispatch("POST", "/switch/" + path, value or {})

    def provider(self, cli="claude", entry_id="test", **kwargs):
        data = {"id": entry_id, "cli": cli, "name": "Test API", "baseUrl": "https://api.example.test/v1",
                "model": "model-test", "apiKey": "private-test-token"}
        data.update(kwargs)
        self.post("providers/save", data)
        return data

    def resource(self, cli="claude", kind="mcp", entry_id="resource", name="example", content=None):
        content = content or ('{"command":"node","args":["server.js"],"env":{"TOKEN":"local"}}' if kind == "mcp" else "---\nname: example\ndescription: Example skill\n---\n# instructions\n" if kind == "skill" else "# instructions\n")
        data = {"id": entry_id, "cli": cli, "kind": kind, "name": name, "content": content}
        self.post("resources/save", data)
        return data

    def write(self, relative, value):
        path = self.home / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(value, encoding="utf-8")
        return path

    def test_claude_switch_preserves_permissions_hooks_and_removes_stale_models(self):
        path = self.write(".claude/settings.json", json.dumps({"permissions": {"allow": ["Read"]}, "hooks": {"Stop": []},
            "env": {"CUSTOM": "keep", "ANTHROPIC_API_KEY": "old", "ANTHROPIC_DEFAULT_OPUS_MODEL": "stale"}}))
        self.provider()
        self.post("providers/activate", {"id": "test"})
        value = json.loads(path.read_text())
        self.assertEqual(value["permissions"], {"allow": ["Read"]})
        self.assertEqual(value["hooks"], {"Stop": []})
        self.assertEqual(value["env"]["CUSTOM"], "keep")
        self.assertEqual(value["env"]["ANTHROPIC_AUTH_TOKEN"], "private-test-token")
        self.assertNotIn("ANTHROPIC_API_KEY", value["env"])
        self.assertNotIn("ANTHROPIC_DEFAULT_OPUS_MODEL", value["env"])

    def test_codex_switch_preserves_comments_features_mcp_and_unrelated_providers(self):
        path = self.write(".codex/config.toml", '# keep this comment\nmodel="old" # old model\nmodel_provider="old"\n[features]\nweb_search=true\n[mcp_servers.keep]\ncommand="node"\n[model_providers.old]\nbase_url="https://old.test"\n')
        self.write(".codex/auth.json", '{"tokens":{"refresh_token":"old"},"last_refresh":"old","other":true}')
        self.provider("codex")
        self.post("providers/activate", {"id": "test"})
        config = tomllib.loads(path.read_text())
        self.assertEqual(config["model_provider"], "novacode")
        self.assertEqual(config["model_providers"]["novacode"]["wire_api"], "responses")
        self.assertEqual(config["features"], {"web_search": True})
        self.assertEqual(config["mcp_servers"]["keep"], {"command": "node"})
        self.assertIn("# keep this comment", path.read_text())
        auth = json.loads((self.home / ".codex/auth.json").read_text())
        self.assertEqual(auth["auth_mode"], "apikey")
        self.assertNotIn("tokens", auth)
        self.assertTrue(auth["other"])

    def test_gemini_switch_changes_auth_mode_and_preserves_unrelated_env(self):
        path = self.write(".gemini/.env", '# keep\nCUSTOM=1\nexport GEMINI_API_KEY=old\nGEMINI_MODEL=old\n')
        settings = self.write(".gemini/settings.json", '{"security":{"auth":{"selectedType":"oauth-personal"}},"theme":"dark"}')
        self.provider("gemini")
        self.post("providers/activate", {"id": "test"})
        self.assertIn("CUSTOM=1", path.read_text())
        self.assertEqual(path.read_text().count("GEMINI_API_KEY="), 1)
        self.assertEqual(json.loads(settings.read_text())["security"]["auth"]["selectedType"], "gemini-api-key")
        self.assertEqual(json.loads(settings.read_text())["theme"], "dark")

    def test_opencode_switch_preserves_existing_provider_and_mcp(self):
        path = self.write(".config/opencode/opencode.json", '{"provider":{"keep":{"name":"Keep"}},"mcp":{"keep":{"type":"local"}}}')
        self.provider("opencode")
        self.post("providers/activate", {"id": "test"})
        config = json.loads(path.read_text())
        self.assertEqual(config["model"], "novacode/model-test")
        self.assertIn("keep", config["provider"])
        self.assertIn("keep", config["mcp"])

    def test_rejects_opencode_jsonc_without_silent_override(self):
        path = self.write(".config/opencode/opencode.jsonc", "// existing user configuration\n{}")
        self.provider("opencode")
        with self.assertRaisesRegex(ValueError, "jsonc"):
            self.post("providers/activate", {"id": "test"})
        self.assertTrue(path.exists())
        self.assertFalse((path.parent / "opencode.json").exists())

    def test_invalid_configuration_fails_before_any_write(self):
        path = self.write(".codex/config.toml", 'model = "broken')
        self.provider("codex")
        with self.assertRaises(ValueError):
            self.post("providers/activate", {"id": "test"})
        self.assertEqual(path.read_text(), 'model = "broken')
        self.assertFalse((path.parent / "auth.json").exists())

    def test_backup_restores_original_auth_and_config_bytes(self):
        path = self.write(".codex/config.toml", '# original\nmodel="old"\n')
        auth = self.write(".codex/auth.json", '{"tokens":{"refresh_token":"original"}}')
        before = (path.read_bytes(), auth.read_bytes())
        self.provider("codex")
        state = self.post("providers/activate", {"id": "test"})
        backup = next(row for row in state["backups"] if row["label"].startswith("Provider:"))
        self.post("backups/restore", {"id": backup["id"]})
        self.assertEqual(before, (path.read_bytes(), auth.read_bytes()))
        self.assertNotIn("codex", self.service.view()["active"])

    def test_restore_refuses_externally_modified_files(self):
        self.provider()
        state = self.post("providers/activate", {"id": "test"})
        backup = next(row for row in state["backups"] if row["label"].startswith("Provider:"))
        path = self.home / ".claude/settings.json"
        path.write_text('{"external":true}')
        with self.assertRaisesRegex(ValueError, "changed"):
            self.post("backups/restore", {"id": backup["id"]})
        self.assertEqual(path.read_text(), '{"external":true}')

    def test_partial_write_failure_rolls_back_all_files(self):
        path = self.write(".codex/config.toml", 'model="original"\n')
        self.provider("codex")
        original = storage.atomic_write
        failed = False

        def failing(target, content):
            nonlocal failed
            if Path(target).name == "auth.json" and not failed:
                failed = True
                raise OSError("simulated disk failure")
            return original(target, content)

        with patch.object(storage, "atomic_write", side_effect=failing), self.assertRaises(OSError):
            self.post("providers/activate", {"id": "test"})
        self.assertEqual(path.read_text(), 'model="original"\n')
        self.assertFalse((path.parent / "auth.json").exists())
        self.assertEqual(self.service.view()["active"], {})

    def test_pending_journal_recovers_after_process_interruption(self):
        path = self.write(".claude/settings.json", "changed")
        journal = {"files": [{"path": str(path), "before": base64.b64encode(b"original").decode()}]}
        storage.atomic_write(self.service.storage.directory / "pending.json", json.dumps(journal).encode())
        self.service.view()
        self.assertEqual(path.read_text(), "original")
        self.assertFalse((self.service.storage.directory / "pending.json").exists())

    def test_secret_is_hidden_in_state_and_blank_edit_keeps_key(self):
        profile = self.provider()
        state = self.service.view()
        self.assertNotIn("private-test-token", json.dumps(state))
        profile["apiKey"] = ""
        self.post("providers/save", profile)
        self.assertEqual(self.post("export")["data"]["providers"][0]["apiKey"], "private-test-token")

    def test_editing_active_provider_updates_live_config(self):
        profile = self.provider()
        self.post("providers/activate", {"id": "test"})
        profile["model"] = "updated"
        self.post("providers/save", profile)
        value = json.loads((self.home / ".claude/settings.json").read_text())
        self.assertEqual(value["env"]["ANTHROPIC_MODEL"], "updated")
        with self.assertRaises(ValueError):
            self.post("providers/delete", {"id": "test"})

    def test_mcp_sync_and_disable_preserve_unrelated_servers_for_all_clis(self):
        for cli in ("claude", "codex", "gemini", "opencode"):
            with self.subTest(cli=cli):
                self.resource(cli, entry_id=cli)
                self.post("resources/toggle", {"id": cli})
                if cli == "codex":
                    path = self.home / ".codex/config.toml"
                    value = tomllib.loads(path.read_text())["mcp_servers"]
                else:
                    path = {"claude": self.home / ".claude.json", "gemini": self.home / ".gemini/settings.json", "opencode": self.home / ".config/opencode/opencode.json"}[cli]
                    value = json.loads(path.read_text())["mcp" if cli == "opencode" else "mcpServers"]
                self.assertIn("example", value)
                if cli == "opencode":
                    self.assertEqual(value["example"]["command"], ["node", "server.js"])
                    self.assertEqual(value["example"]["environment"], {"TOKEN": "local"})
                self.post("resources/toggle", {"id": cli})
                config = tomllib.loads(path.read_text()) if cli == "codex" else json.loads(path.read_text())
                servers = config.get("mcp_servers" if cli == "codex" else "mcp" if cli == "opencode" else "mcpServers", {})
                self.assertNotIn("example", servers)

    def test_prompt_switch_is_exclusive_and_backup_recovers_user_prompt(self):
        path = self.write(".claude/CLAUDE.md", "original prompt")
        self.resource(kind="prompt", entry_id="one", name="One", content="first prompt")
        self.resource(kind="prompt", entry_id="two", name="Two", content="second prompt")
        self.post("resources/toggle", {"id": "one"})
        state = self.post("resources/toggle", {"id": "two"})
        self.assertEqual(path.read_text(), "second prompt")
        enabled = [row["id"] for row in state["resources"] if row["enabled"]]
        self.assertEqual(enabled, ["two"])
        with self.assertRaisesRegex(ValueError, "Restore"):
            self.post("resources/toggle", {"id": "two"})

    def test_codex_skill_uses_agents_directory(self):
        self.resource(cli="codex", kind="skill", content="---\nname: example\ndescription: Example skill\n---\nInstructions")
        self.post("resources/toggle", {"id": "resource"})
        path = self.home / ".agents/skills/example/SKILL.md"
        self.assertTrue(path.exists())
        self.post("resources/toggle", {"id": "resource"})
        self.assertFalse(path.exists())

    def test_names_cannot_escape_managed_directories(self):
        for name in ("../escape", "/absolute", "name.with.dot", ""):
            with self.subTest(name=name), self.assertRaises(ValueError):
                self.resource(kind="skill", name=name)

    def test_rejects_duplicate_resource_names(self):
        self.resource()
        with self.assertRaisesRegex(ValueError, "already exists"):
            self.resource(entry_id="other")

    def test_invalid_mcp_shapes_and_skill_frontmatter_are_rejected(self):
        for spec in ({"command": ["node"]}, {"command": "node", "args": "server.js"},
                     {"url": "file:///private"}, {"command": "node", "env": {"KEY": 1}}):
            with self.subTest(spec=spec), self.assertRaises(ValueError):
                self.resource(content=json.dumps(spec))
        with self.assertRaisesRegex(ValueError, "frontmatter"):
            self.resource(kind="skill", content="# Missing frontmatter")

    def test_import_requires_arrays(self):
        with self.assertRaisesRegex(ValueError, "arrays"):
            self.post("import", {"data": {"version": 1, "providers": None}})

    def test_import_export_preserves_keys_but_does_not_activate(self):
        self.provider()
        self.resource()
        exported = self.post("export")["data"]
        other = SwitchService(self.home / "other", self.home / "other/switch", {})
        result = other.dispatch("POST", "/switch/import", {"data": exported})
        self.assertEqual(result["active"], {})
        self.assertFalse(result["resources"][0]["enabled"])
        self.assertTrue(result["providers"][0]["hasApiKey"])
        self.assertEqual(other.dispatch("POST", "/switch/export", {})["data"]["providers"][0]["apiKey"], "private-test-token")

    def test_import_rejects_active_conflicts_and_duplicate_ids(self):
        self.provider()
        self.post("providers/activate", {"id": "test"})
        data = self.post("export")["data"]
        with self.assertRaisesRegex(ValueError, "active provider"):
            self.post("import", {"data": data})
        data["providers"].append(data["providers"][0])
        with self.assertRaisesRegex(ValueError, "Duplicate IDs"):
            self.post("import", {"data": data})

    def test_import_current_claude_configuration(self):
        self.provider()
        self.post("providers/activate", {"id": "test"})
        state = self.post("providers/import-current", {"cli": "claude"})
        self.assertEqual(len(state["providers"]), 2)
        self.assertTrue(state["providers"][1]["hasApiKey"])

    def test_custom_config_roots_are_respected(self):
        service = SwitchService(self.home, self.home / "switch2", {"CODEX_HOME": str(self.home / "custom-codex")})
        profile = self.provider("codex")
        service.dispatch("POST", "/switch/providers/save", profile)
        service.dispatch("POST", "/switch/providers/activate", {"id": "test"})
        self.assertTrue((self.home / "custom-codex/config.toml").exists())

    def test_parallel_service_instances_do_not_lose_updates(self):
        def save(index):
            service = SwitchService(self.home, self.home / "switch", {})
            profile = {"id": "p" + str(index), "cli": "claude", "name": "Concurrent", "baseUrl": "https://example.test", "model": "test", "apiKey": "test"}
            service.dispatch("POST", "/switch/providers/save", profile)
        with ThreadPoolExecutor(max_workers=4) as pool:
            list(pool.map(save, range(12)))
        self.assertEqual(len(self.service.view()["providers"]), 12)

    def test_toml_multiline_managed_value_is_rejected_without_corruption(self):
        source = 'model = """old\nmultiline"""\n[features]\nflag=true\n'
        with self.assertRaises(ValueError):
            patch_toml(source, {"model": "new"})

    def test_toml_dotted_keys_and_nested_mcp_env_are_preserved(self):
        source = 'features.enabled=true\n[mcp_servers.example]\ncommand="old"\n[mcp_servers.example.env]\nKEY="old"\n[other]\nvalue=1\n'
        value = patch_toml(source, tables={("mcp_servers", "example"): {"command": "new", "env": {"KEY": "new"}}})
        result = tomllib.loads(value.decode())
        self.assertEqual(result["features"], {"enabled": True})
        self.assertEqual(result["other"], {"value": 1})
        self.assertEqual(result["mcp_servers"]["example"]["env"], {"KEY": "new"})

    def test_url_validation_rejects_embedded_credentials_and_non_http(self):
        for url in ("file:///tmp/test", "https://user:password@example.test", "https://example.test?q=secret", "https://example.test/#fragment"):
            with self.subTest(url=url), self.assertRaises(ValueError):
                self.provider(baseUrl=url)


class WebTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        home = Path(self.temp.name)
        self.server = create_server(SwitchService(home, home / "switch", {}))
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)
        self.thread.start()

    def tearDown(self):
        self.server.shutdown()
        self.server.server_close()
        self.thread.join(2)
        self.temp.cleanup()

    def request(self, method, path, body=None, headers=None):
        connection = http.client.HTTPConnection("127.0.0.1", self.server.server_address[1], timeout=5)
        connection.request(method, path, body, headers or {})
        response = connection.getresponse()
        status, content, response_headers = response.status, response.read(), dict(response.getheaders())
        connection.close()
        return status, content, response_headers

    def test_api_requires_token(self):
        self.assertEqual(self.request("GET", "/switch/state")[0], 401)
        status, content, _ = self.request("GET", "/switch/state", headers={"Authorization": "Bearer " + self.server.novacode_token})
        self.assertEqual(status, 200)
        self.assertEqual(json.loads(content)["version"], 1)

    def test_origin_and_dns_rebinding_host_are_rejected(self):
        headers = {"Authorization": "Bearer " + self.server.novacode_token, "Origin": "https://external.test"}
        self.assertEqual(self.request("GET", "/switch/state", headers=headers)[0], 403)
        headers.pop("Origin")
        headers["Host"] = "external.test"
        self.assertEqual(self.request("GET", "/switch/state", headers=headers)[0], 403)

    def test_assets_are_served_with_csp_and_no_embedded_token(self):
        for path, content_type in (("/", "text/html"), ("/app.js", "text/javascript"), ("/style.css", "text/css")):
            with self.subTest(path=path):
                status, content, headers = self.request("GET", path)
                self.assertEqual(status, 200)
                self.assertIn(content_type, headers["Content-Type"])
                self.assertIn("frame-ancestors 'none'", headers["Content-Security-Policy"])
                self.assertNotIn(self.server.novacode_token.encode(), content)

    def test_json_body_is_required_and_invalid_payload_rejected(self):
        headers = {"Authorization": "Bearer " + self.server.novacode_token}
        self.assertEqual(self.request("POST", "/switch/export", "{}", headers)[0], 415)
        headers["Content-Type"] = "application/json"
        self.assertEqual(self.request("POST", "/switch/import", "[]", headers)[0], 422)
        self.assertEqual(self.request("POST", "/switch/export", "{}", headers)[0], 200)


class PackagingTest(unittest.TestCase):
    def test_linux_archive_has_executable_launcher_and_runs_without_checkout(self):
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / "package.tar.gz"
            subprocess.run([sys.executable, str(REPO / "tools/build-linux.py"), "--output", str(output)], check=True, capture_output=True)
            with tarfile.open(output) as archive:
                launcher = archive.getmember("novacode-linux/apps/linux/novacode")
                self.assertEqual(launcher.mode, 0o755)
                self.assertFalse(any("__pycache__" in name for name in archive.getnames()))
                archive.extractall(Path(directory), filter="data")
            result = subprocess.run([sys.executable, str(Path(directory) / "novacode-linux/apps/linux/novacode.py"), "--home", str(Path(directory) / "test-home"), "status"], capture_output=True, text=True, check=True)
            self.assertEqual(json.loads(result.stdout)["providers"], [])
            if sys.platform == "linux":
                result = subprocess.run(["bash", str(Path(directory) / "novacode-linux/apps/linux/novacode"), "--home", str(Path(directory) / "launcher-home"), "status"], capture_output=True, text=True, check=True)
                self.assertEqual(json.loads(result.stdout)["providers"], [])


if __name__ == "__main__":
    unittest.main()
