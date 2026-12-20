import copy
import json
import os
from pathlib import Path
from urllib.parse import urlsplit
import uuid
import threading

from .adapters import Adapters, CLIS, identifier, read_json, tomllib
from .storage import Storage


PRESETS = [
    {"cli": "claude", "name": "Anthropic API", "baseUrl": "https://api.anthropic.com", "model": ""},
    {"cli": "codex", "name": "OpenAI API", "baseUrl": "https://api.openai.com/v1", "model": ""},
    {"cli": "gemini", "name": "Google Gemini API", "baseUrl": "https://generativelanguage.googleapis.com", "model": ""},
    {"cli": "opencode", "name": "OpenAI-compatible API", "baseUrl": "https://api.openai.com/v1", "model": ""},
]


class SwitchService:
    def __init__(self, home=None, directory=None, environ=None):
        environ = dict(os.environ) if environ is None else environ
        self.home = Path(home or Path.home()).resolve()
        default = Path(environ.get("XDG_CONFIG_HOME", self.home / ".config")) / "novacode"
        self.storage = Storage(directory or environ.get("NOVACODE_SWITCH_HOME") or default)
        self.adapters = Adapters(self.home, environ)
        self.environ = dict(environ)
        self._cli_manager = None
        self._cli_lock = threading.Lock()
        from .accounts import AccountManager
        self.accounts = AccountManager(self)

    def cli_manager(self):
        with self._cli_lock:
            if self._cli_manager is None:
                from .cli_manager import CliManager
                self._cli_manager = CliManager(self.home, self.environ)
            return self._cli_manager

    def has_active_cli_jobs(self):
        return (self._cli_manager is not None and self._cli_manager.has_active_jobs()) or self.accounts.has_active_jobs()

    def _provider(self, value, old=None):
        if not isinstance(value, dict):
            raise ValueError("Provider must be an object")
        result = {key: value.get(key, "") for key in ("name", "cli", "baseUrl", "model", "apiKey")}
        result["id"] = identifier(value.get("id") or uuid.uuid4().hex)
        result["authMode"] = value.get("authMode", "api")
        result["protocol"] = value.get("protocol", (old or {}).get("protocol", {"claude": "anthropic", "gemini": "gemini"}.get(result["cli"], "openai")))
        if result["protocol"] not in ("openai", "anthropic", "gemini"):
            raise ValueError("Unsupported model protocol")
        if result["authMode"] not in ("api", "official"):
            raise ValueError("Unsupported authentication mode")
        if result["authMode"] == "official":
            if result["cli"] not in CLIS or not isinstance(result["name"], str) or not result["name"].strip():
                raise ValueError("Official provider requires a name and supported CLI")
            result.update(baseUrl="", apiKey="", model="", models=[], name=result["name"].strip())
            return result
        if old and not result["apiKey"]:
            result["apiKey"] = old["apiKey"]
        raw_models = value.get("models")
        models = []
        if isinstance(raw_models, list):
            seen = set()
            for item in raw_models[:200]:
                if isinstance(item, str):
                    mid = item.strip()
                    if mid and len(mid) <= 200 and not any(ord(char) < 32 for char in mid) and mid not in seen:
                        seen.add(mid)
                        models.append(mid)
        if not (isinstance(result["model"], str) and result["model"].strip()) and models:
            result["model"] = models[0]
        if any(not isinstance(item, str) or not item.strip() for item in result.values()):
            raise ValueError("Name, CLI, base URL, model and API key are required")
        if result["cli"] not in CLIS:
            raise ValueError("Unsupported CLI")
        if any(len(result[key]) > limit for key, limit in (("name", 200), ("model", 200), ("baseUrl", 4096), ("apiKey", 8192))):
            raise ValueError("Provider field exceeds its size limit")
        if any(ord(char) < 32 for key in ("name", "model", "baseUrl", "apiKey") for char in result[key]):
            raise ValueError("Provider fields cannot contain control characters")
        for key in ("name", "baseUrl", "model"):
            result[key] = result[key].strip()
        if result["model"] not in models:
            models.insert(0, result["model"])
        elif models[0] != result["model"]:
            models.remove(result["model"])
            models.insert(0, result["model"])
        result["models"] = models
        url = urlsplit(result["baseUrl"])
        if url.scheme not in ("http", "https") or not url.hostname or url.username or url.password or url.query or url.fragment:
            raise ValueError("Base URL must be an HTTP(S) endpoint without credentials, query or fragment")
        if any(char in result["apiKey"] for char in "\r\n\x00"):
            raise ValueError("API key cannot contain control characters")
        result["baseUrl"] = result["baseUrl"].rstrip("/")
        return result

    def _resource(self, value):
        if not isinstance(value, dict):
            raise ValueError("Resource must be an object")
        result = {key: value.get(key, "") for key in ("name", "cli", "kind", "content")}
        result["id"] = identifier(value.get("id") or uuid.uuid4().hex)
        if any(not isinstance(item, str) or not item.strip() for item in result.values()):
            raise ValueError("Resource fields are required")
        if result["cli"] not in CLIS or result["kind"] not in ("mcp", "prompt", "skill"):
            raise ValueError("Unsupported CLI or resource type")
        if result["kind"] in ("mcp", "skill"):
            identifier(result["name"])
        if len(result["content"].encode()) > 1024 * 1024:
            raise ValueError("Resource exceeds 1 MiB")
        result["content"] = result["content"].replace("\r\n", "\n")
        self.adapters.resource(result)
        if result["kind"] == "skill":
            from .adapters import skill_files
            result["files"] = value.get("files", {})
            skill_files(result)
            if "source" in value:
                if not isinstance(value["source"], dict):
                    raise ValueError("Invalid skill source")
                result["source"] = value["source"]
        result["enabled"] = False
        return result

    def _find(self, rows, entry_id):
        for row in rows:
            if row["id"] == entry_id:
                return row
        raise ValueError("Entry does not exist")

    def view(self):
        with self.storage.locked():
            return self._view()

    def _view(self):
        state = self.storage.read()
        result = copy.deepcopy(state)
        for profile in result["providers"]:
            profile["hasApiKey"] = bool(profile.pop("apiKey", ""))
        result["backups"] = self.storage.list_backups()
        result["presets"] = PRESETS
        result["targets"] = {cli: [str(path) for path in paths] for cli, paths in self.adapters.targets().items()}
        result["capabilities"] = {"providers": list(CLIS), "mcp": list(CLIS), "skills": list(CLIS),
                                  "prompts": ["claude", "codex", "gemini"], "proxy": False,
                                  "cloudSync": False, "cliManagement": True, "usage": "Android session usage screen"}
        return result

    def dispatch(self, method, path, payload=None):
        if not path.startswith("/switch/"):
            raise ValueError("Unknown switch endpoint")
        payload = {} if payload is None else payload
        if not isinstance(payload, dict):
            raise ValueError("Request must be an object")
        if path == "/switch/models" and method == "POST":
            from .models import discover_models
            request = dict(payload)
            if not request.get("apiKey") and request.get("id"):
                with self.storage.locked():
                    profile = self._find(self.storage.read()["providers"], request["id"])
                    if request.get("cli") != profile["cli"]:
                        raise ValueError("Provider CLI does not match")
                    request["apiKey"] = profile["apiKey"]
            return discover_models(request)
        if path == "/switch/mcp/test" and method == "POST":
            from .mcp import test_mcp
            with self.storage.locked():
                resource = self._find(self.storage.read()["resources"], payload.get("id"))
                if resource["kind"] != "mcp":
                    raise ValueError("Expected an MCP resource")
                spec = json.loads(resource["content"])
            return test_mcp(spec, self.environ)
        if path in ("/switch/skills/import", "/switch/skills/update") and method == "POST":
            from .skills import fetch_skill
            with self.storage.locked():
                old = self._find(self.storage.read()["resources"], payload.get("id")) if path.endswith("update") else None
                source = old.get("source", {}) if old else payload.get("source", {})
                cli = old["cli"] if old else payload.get("cli")
            imported = fetch_skill(source, cli, self.environ)
            if old:
                imported.update(id=old["id"], name=old["name"])
            elif payload.get("name"):
                imported["name"] = payload["name"]
            return self.dispatch("POST", "/switch/resources/save", imported)
        if path == "/switch/accounts" or path.startswith("/switch/accounts/"):
            return self.accounts.dispatch(method, path, payload)
        if path == "/switch/clis" or path.startswith("/switch/clis/"):
            return self.cli_manager().dispatch(method, path, payload)
        with self.storage.locked():
            if method == "GET" and path == "/switch/state":
                return self._view()
            if method != "POST":
                raise ValueError("Unsupported switch method")
            state = self.storage.read()
            changes = {}
            label = path.removeprefix("/switch/")
            if path == "/switch/providers/save":
                old = next((row for row in state["providers"] if row["id"] == payload.get("id")), None)
                profile = self._provider(payload, old)
                if old and state["active"].get(old["cli"]) == old["id"]:
                    if profile["cli"] != old["cli"]:
                        raise ValueError("Cannot change the CLI of an active provider")
                    changes = self.adapters.provider(profile)
                state["providers"] = [row for row in state["providers"] if row["id"] != profile["id"]] + [profile]
            elif path == "/switch/providers/activate":
                profile = self._find(state["providers"], payload.get("id"))
                changes = self.adapters.provider(profile)
                state["active"][profile["cli"]] = profile["id"]
                label = "Provider: " + profile["name"]
            elif path == "/switch/providers/delete":
                profile = self._find(state["providers"], payload.get("id"))
                if state["active"].get(profile["cli"]) == profile["id"]:
                    raise ValueError("Switch to another provider or restore the switch before deleting")
                state["providers"].remove(profile)
            elif path == "/switch/resources/save":
                old = next((row for row in state["resources"] if row["id"] == payload.get("id")), None)
                resource = self._resource(payload)
                for row in state["resources"]:
                    if row["id"] != resource["id"] and (row["cli"], row["kind"], row["name"]) == (resource["cli"], resource["kind"], resource["name"]):
                        raise ValueError("Resource name already exists for this CLI")
                if old and old["enabled"]:
                    if any(old[key] != resource[key] for key in ("cli", "kind", "name")):
                        raise ValueError("Disable the resource before changing its CLI, kind or name")
                    resource["enabled"] = True
                    changes = self.adapters.resource(resource)
                    if resource["kind"] == "skill":
                        previous = self.adapters.resource(old)
                        changes.update({path: None for path in previous if path not in changes})
                state["resources"] = [row for row in state["resources"] if row["id"] != resource["id"]] + [resource]
            elif path == "/switch/resources/toggle":
                resource = self._find(state["resources"], payload.get("id"))
                if resource["kind"] == "prompt" and resource["enabled"]:
                    raise ValueError("Restore the activation backup to recover the previous prompt")
                resource["enabled"] = not resource["enabled"]
                if resource["kind"] == "prompt":
                    for row in state["resources"]:
                        if row["id"] != resource["id"] and row["cli"] == resource["cli"] and row["kind"] == "prompt":
                            row["enabled"] = False
                changes = self.adapters.resource(resource, resource["enabled"])
            elif path == "/switch/resources/delete":
                resource = self._find(state["resources"], payload.get("id"))
                if resource["enabled"]:
                    raise ValueError("Disable or restore the resource before deleting")
                state["resources"].remove(resource)
            elif path == "/switch/export":
                return {"data": state}
            elif path == "/switch/import":
                imported = payload.get("data")
                if not isinstance(imported, dict) or imported.get("version") != 1:
                    raise ValueError("Expected a NovaCode version 1 export")
                if not isinstance(imported.get("providers", []), list) or not isinstance(imported.get("resources", []), list):
                    raise ValueError("Providers and resources must be arrays")
                providers = [self._provider(row) for row in imported.get("providers", [])]
                resources = [self._resource(row) for row in imported.get("resources", [])]
                for rows in (providers, resources):
                    if len({row["id"] for row in rows}) != len(rows):
                        raise ValueError("Duplicate IDs in import")
                if len({(row["cli"], row["kind"], row["name"]) for row in resources}) != len(resources):
                    raise ValueError("Duplicate resource names in import")
                for imported_row in providers:
                    existing = next((row for row in state["providers"] if row["id"] == imported_row["id"]), None)
                    if existing and state["active"].get(existing["cli"]) == existing["id"]:
                        raise ValueError("Import conflicts with an active provider; restore or change its ID")
                for imported_row in resources:
                    existing = next((row for row in state["resources"] if row["id"] == imported_row["id"]), None)
                    if existing and existing["enabled"]:
                        raise ValueError("Import conflicts with an enabled resource; disable or change its ID")
                    if any(row["id"] != imported_row["id"] and (row["cli"], row["kind"], row["name"]) == (imported_row["cli"], imported_row["kind"], imported_row["name"]) for row in state["resources"]):
                        raise ValueError("Imported resource name conflicts with an existing resource")
                state["providers"] = [row for row in state["providers"] if row["id"] not in {item["id"] for item in providers}] + providers
                state["resources"] = [row for row in state["resources"] if row["id"] not in {item["id"] for item in resources}] + resources
            elif path == "/switch/backups/restore":
                self.storage.restore(str(payload.get("id", "")))
                return self._view()
            elif path == "/switch/providers/import-current":
                cli = payload.get("cli")
                profile = self._current(cli)
                profile["name"] = payload.get("name") or "Imported " + cli
                profile = self._provider(profile)
                state["providers"].append(profile)
            else:
                raise ValueError("Unknown switch endpoint")
            self.storage.apply(changes, state, label)
            return self._view()

    def prepare_official(self, cli):
        with self.storage.locked():
            state = self.storage.read()
            existing = next((row for row in state["providers"] if row["cli"] == cli and row.get("authMode") == "official"), None)
            profile = existing or self._provider({"name": "Official " + cli, "cli": cli, "authMode": "official"})
            changes = self.adapters.provider(profile)
            if existing is None:
                state["providers"].append(profile)
            state["active"][cli] = profile["id"]
            self.storage.apply(changes, state, "Official account: " + cli)

    def _current(self, cli):
        result = {"cli": cli}
        if cli == "claude":
            env = read_json(self.adapters.claude / "settings.json").get("env", {})
            result.update(baseUrl=env.get("ANTHROPIC_BASE_URL", "https://api.anthropic.com"),
                          apiKey=env.get("ANTHROPIC_AUTH_TOKEN") or env.get("ANTHROPIC_API_KEY", ""), model=env.get("ANTHROPIC_MODEL", ""))
        elif cli == "codex":
            config = tomllib.loads((self.adapters.codex / "config.toml").read_text("utf-8"))
            provider = config.get("model_providers", {}).get(config.get("model_provider"), {})
            auth = read_json(self.adapters.codex / "auth.json")
            result.update(baseUrl=provider.get("base_url", "https://api.openai.com/v1"), apiKey=auth.get("OPENAI_API_KEY", ""), model=config.get("model", ""))
        elif cli == "gemini":
            env = {}
            for line in (self.adapters.gemini / ".env").read_text("utf-8").splitlines():
                if "=" in line and not line.lstrip().startswith("#"):
                    key, value = line.split("=", 1)
                    value = value.strip()
                    env[key.strip().removeprefix("export ")] = json.loads(value) if value.startswith('"') else value.strip("'")
            result.update(baseUrl=env.get("GOOGLE_GEMINI_BASE_URL", "https://generativelanguage.googleapis.com"), apiKey=env.get("GEMINI_API_KEY", ""), model=env.get("GEMINI_MODEL", ""))
        elif cli == "opencode":
            config = read_json(self.adapters.config / "opencode.json")
            name, _, model = config.get("model", "").partition("/")
            options = config.get("provider", {}).get(name, {}).get("options", {})
            result.update(baseUrl=options.get("baseURL", ""), apiKey=options.get("apiKey", ""), model=model)
        else:
            raise ValueError("Unsupported CLI")
        return result
