import base64
from pathlib import PurePosixPath
import copy
import json
import re
import tomllib
from pathlib import Path


CLIS = ("claude", "codex", "gemini", "opencode")
KEY = re.compile(r"[A-Za-z0-9_-]{1,80}\Z")


def identifier(value):
    if not isinstance(value, str) or not KEY.fullmatch(value):
        raise ValueError("Identifier must contain 1–80 letters, digits, underscores or hyphens")
    return value


def read_json(path):
    if not path.exists():
        return {}
    value = json.loads(path.read_text("utf-8"))
    if not isinstance(value, dict):
        raise ValueError(f"Expected a JSON object: {path.name}")
    return value


def json_bytes(value):
    return (json.dumps(value, ensure_ascii=False, indent=2) + "\n").encode("utf-8")


def toml_value(value):
    if isinstance(value, str):
        return json.dumps(value, ensure_ascii=False)
    if isinstance(value, bool):
        return str(value).lower()
    if isinstance(value, (int, float)):
        return json.dumps(value, allow_nan=False)
    if isinstance(value, list):
        return "[" + ", ".join(toml_value(item) for item in value) + "]"
    if isinstance(value, dict):
        return "{ " + ", ".join(f"{toml_value(str(k))} = {toml_value(v)}" for k, v in value.items()) + " }"
    raise ValueError("Unsupported TOML value")


def populated_tables(value):
    if not isinstance(value, dict):
        return value
    return {key: populated_tables(item) for key, item in value.items()
            if not isinstance(item, dict) or populated_tables(item)}


def patch_toml(source, top=None, tables=None):
    top, tables = top or {}, tables or {}
    original = tomllib.loads(source)
    expected = copy.deepcopy(original)
    for key, value in top.items():
        if value is None:
            expected.pop(key, None)
        else:
            expected[key] = value
    for keys, value in tables.items():
        node = expected
        for key in keys[:-1]:
            node = node.setdefault(key, {})
        if value is None:
            node.pop(keys[-1], None)
        else:
            node[keys[-1]] = value
    output, section = [], ()
    for line in source.splitlines(keepends=True):
        if re.match(r"^\s*\[", line):
            try:
                node = tomllib.loads(line.strip() + "\n__novacode_probe = true\n")
                keys = []
                while isinstance(node, dict) and "__novacode_probe" not in node and len(node) == 1:
                    key, node = next(iter(node.items()))
                    keys.append(key)
                if isinstance(node, dict) and node.get("__novacode_probe") is True:
                    section = tuple(keys)
            except tomllib.TOMLDecodeError:
                pass
        if any(section[:len(keys)] == keys for keys in tables):
            continue
        if not section and any(re.match(r"^\s*(?:" + re.escape(key) + r'|"' + re.escape(key) + r'"|\x27' + re.escape(key) + r"\x27)\s*=", line) for key in top):
            continue
        output.append(line)
    prefix = "".join(f"{toml_value(key)} = {toml_value(value)}\n" for key, value in top.items() if value is not None)
    suffix = ""
    for keys, value in tables.items():
        if value is not None:
            suffix += "\n[" + ".".join(toml_value(key) for key in keys) + "]\n"
            suffix += "".join(f"{toml_value(str(k))} = {toml_value(v)}\n" for k, v in value.items())
    result = prefix + "".join(output) + "\n" + suffix
    if populated_tables(tomllib.loads(result)) != populated_tables(expected):
        raise ValueError("Complex TOML layout cannot be edited safely; simplify the managed fields first")
    return result.encode("utf-8")


class Adapters:
    def __init__(self, home, environ):
        self.home = Path(home).resolve()
        self.claude = self._directory(environ.get("CLAUDE_CONFIG_DIR"), ".claude")
        self.codex = self._directory(environ.get("CODEX_HOME"), ".codex")
        self.gemini = self.home / ".gemini"
        self.config = self._directory(environ.get("XDG_CONFIG_HOME"), ".config") / "opencode"

    def _directory(self, override, default):
        return Path(override).expanduser().resolve() if override else self.home / default

    def targets(self):
        return {
            "claude": [self.claude / "settings.json", self.home / ".claude.json", self.claude / "CLAUDE.md"],
            "codex": [self.codex / "config.toml", self.codex / "auth.json", self.codex / "AGENTS.md"],
            "gemini": [self.gemini / ".env", self.gemini / "settings.json", self.gemini / "GEMINI.md"],
            "opencode": [self.config / "opencode.json"],
        }

    def _json_change(self, path, update):
        value = read_json(path)
        update(value)
        return {path: json_bytes(value)}

    def provider(self, profile):
        cli = profile["cli"]
        if profile.get("authMode") == "official":
            return self.official(cli)
        base, key, model = (profile[field] for field in ("baseUrl", "apiKey", "model"))
        if cli == "claude":
            def update(value):
                env = value.setdefault("env", {})
                for name in ("ANTHROPIC_AUTH_TOKEN", "ANTHROPIC_API_KEY", "ANTHROPIC_MODEL", "ANTHROPIC_BASE_URL",
                             "ANTHROPIC_DEFAULT_SONNET_MODEL", "ANTHROPIC_DEFAULT_OPUS_MODEL", "ANTHROPIC_DEFAULT_HAIKU_MODEL"):
                    env.pop(name, None)
                env.update(ANTHROPIC_AUTH_TOKEN=key, ANTHROPIC_BASE_URL=base, ANTHROPIC_MODEL=model)
            return self._json_change(self.claude / "settings.json", update)
        if cli == "codex":
            path = self.codex / "config.toml"
            source = path.read_text("utf-8") if path.exists() else ""
            provider = {"name": profile["name"], "base_url": base, "wire_api": "responses", "requires_openai_auth": True}
            changes = {path: patch_toml(source, {"model_provider": "novacode", "model": model}, {("model_providers", "novacode"): provider})}
            auth = read_json(self.codex / "auth.json")
            auth["OPENAI_API_KEY"] = key
            auth.pop("tokens", None)
            auth.pop("last_refresh", None)
            auth["auth_mode"] = "apikey"
            changes[self.codex / "auth.json"] = json_bytes(auth)
            return changes
        if cli == "gemini":
            path = self.gemini / ".env"
            source = path.read_text("utf-8") if path.exists() else ""
            names = ("GEMINI_API_KEY", "GOOGLE_GEMINI_BASE_URL", "GEMINI_MODEL")
            lines = [line for line in source.splitlines() if not re.match(r"^\s*(?:export\s+)?(?:" + "|".join(names) + r")\s*=", line)]
            lines.extend(f"{name}={json.dumps(value)}" for name, value in zip(names, (key, base, model)))
            settings = read_json(self.gemini / "settings.json")
            settings.setdefault("security", {}).setdefault("auth", {})["selectedType"] = "gemini-api-key"
            return {path: ("\n".join(lines) + "\n").encode(), self.gemini / "settings.json": json_bytes(settings)}
        if cli == "opencode":
            alternate = self.config / "opencode.jsonc"
            if alternate.exists():
                raise ValueError("opencode.jsonc exists; merge it into opencode.json before switching")
            def update(value):
                model_list = [m for m in (profile.get("models") or []) if isinstance(m, str) and m.strip()]
                if model not in model_list:
                    model_list.insert(0, model)
                value.setdefault("provider", {})["novacode"] = {
                    "npm": "@ai-sdk/openai-compatible", "name": profile["name"],
                    "options": {"baseURL": base, "apiKey": key},
                    "models": {m: {"name": m} for m in model_list},
                }
                value["model"] = "novacode/" + model
            return self._json_change(self.config / "opencode.json", update)
        raise ValueError("Unsupported CLI")

    def official(self, cli):
        if cli == "claude":
            def update(value):
                env = value.get("env", {})
                for name in ("ANTHROPIC_AUTH_TOKEN", "ANTHROPIC_API_KEY", "ANTHROPIC_MODEL", "ANTHROPIC_BASE_URL",
                             "ANTHROPIC_DEFAULT_SONNET_MODEL", "ANTHROPIC_DEFAULT_OPUS_MODEL", "ANTHROPIC_DEFAULT_HAIKU_MODEL"):
                    env.pop(name, None)
            return self._json_change(self.claude / "settings.json", update)
        if cli == "codex":
            path = self.codex / "config.toml"
            source = path.read_text("utf-8") if path.exists() else ""
            changes = {path: patch_toml(source, {"model_provider": None, "model": None}, {("model_providers", "novacode"): None})}
            auth = read_json(self.codex / "auth.json")
            auth.pop("OPENAI_API_KEY", None)
            if auth.get("auth_mode") == "apikey":
                auth.pop("auth_mode", None)
            changes[self.codex / "auth.json"] = json_bytes(auth)
            return changes
        if cli == "gemini":
            path = self.gemini / ".env"
            source = path.read_text("utf-8") if path.exists() else ""
            names = ("GEMINI_API_KEY", "GOOGLE_API_KEY", "GOOGLE_GEMINI_BASE_URL", "GEMINI_MODEL", "GOOGLE_GENAI_USE_VERTEXAI")
            lines = [line for line in source.splitlines() if not re.match(r"^\s*(?:export\s+)?(?:" + "|".join(names) + r")\s*=", line)]
            settings = read_json(self.gemini / "settings.json")
            settings.setdefault("security", {}).setdefault("auth", {})["selectedType"] = "oauth-personal"
            return {path: ("\n".join(lines) + "\n").encode(), self.gemini / "settings.json": json_bytes(settings)}
        if cli == "opencode":
            if (self.config / "opencode.jsonc").exists():
                raise ValueError("Merge opencode.jsonc before editing official account settings")
            def update(value):
                value.get("provider", {}).pop("novacode", None)
                if value.get("model", "").startswith("novacode/"):
                    value.pop("model", None)
            return self._json_change(self.config / "opencode.json", update)
        raise ValueError("Unsupported CLI")

    def resource(self, resource, enabled=True):
        cli, kind, name = (resource[field] for field in ("cli", "kind", "name"))
        content = resource["content"]
        if kind == "prompt":
            if cli == "opencode":
                raise ValueError("Global prompt switching supports Claude, Codex and Gemini")
            path = {"claude": self.claude / "CLAUDE.md", "codex": self.codex / "AGENTS.md", "gemini": self.gemini / "GEMINI.md"}[cli]
            return {path: content.encode() if enabled else None}
        if kind == "skill":
            if not content.startswith("---\n") or "\n---" not in content[4:]:
                raise ValueError("Skills require YAML frontmatter with name and description")
            frontmatter = content[4:].split("\n---", 1)[0]
            if not all(re.search(r"^" + field + r":\s*\S", frontmatter, re.MULTILINE) for field in ("name", "description")):
                raise ValueError("Skills require a name and description in frontmatter")
            directory = {"claude": self.claude, "codex": self.home / ".agents", "gemini": self.gemini, "opencode": self.config}[cli]
            target = directory / "skills" / identifier(name)
            changes = {target / "SKILL.md": content.encode() if enabled else None}
            changes.update({target / relative: raw if enabled else None for relative, raw in skill_files(resource).items()})
            return changes
        if kind != "mcp":
            raise ValueError("Unsupported resource type")
        spec = json.loads(content)
        if not isinstance(spec, dict) or not (spec.get("command") or spec.get("url")):
            raise ValueError("MCP requires a command or url")
        if "command" in spec and (not isinstance(spec["command"], str) or not spec["command"].strip()):
            raise ValueError("MCP command must be a nonempty string")
        if "args" in spec and (not isinstance(spec["args"], list) or not all(isinstance(arg, str) for arg in spec["args"])):
            raise ValueError("MCP args must be an array of strings")
        for key in ("env", "headers"):
            if key in spec and (not isinstance(spec[key], dict) or not all(isinstance(k, str) and isinstance(v, str) for k, v in spec[key].items())):
                raise ValueError(f"MCP {key} must be a string map")
        if "url" in spec:
            from urllib.parse import urlsplit
            if not isinstance(spec["url"], str):
                raise ValueError("MCP url must be a string")
            url = urlsplit(spec["url"])
            if url.scheme not in ("https", "http") or not url.hostname:
                raise ValueError("MCP url must be an HTTP(S) endpoint")
        if cli == "codex":
            path = self.codex / "config.toml"
            source = path.read_text("utf-8") if path.exists() else ""
            return {path: patch_toml(source, tables={("mcp_servers", name): spec if enabled else None})}
        if cli == "opencode":
            if (self.config / "opencode.jsonc").exists():
                raise ValueError("opencode.jsonc exists; merge it into opencode.json before editing MCP")
            value = read_json(self.config / "opencode.json")
            if enabled:
                if spec.get("command"):
                    converted = {"type": "local", "command": [spec["command"], *spec.get("args", [])], "enabled": True}
                    if "env" in spec:
                        converted["environment"] = spec["env"]
                else:
                    converted = {"type": "remote", "url": spec["url"], "enabled": True}
                    if "headers" in spec:
                        converted["headers"] = spec["headers"]
                value.setdefault("mcp", {})[name] = converted
            else:
                value.setdefault("mcp", {}).pop(name, None)
            return {self.config / "opencode.json": json_bytes(value)}
        path = self.home / ".claude.json" if cli == "claude" else self.gemini / "settings.json"
        def update(value):
            servers = value.setdefault("mcpServers", {})
            if enabled:
                servers[name] = spec
            else:
                servers.pop(name, None)
        return self._json_change(path, update)


def skill_files(resource):
    files = resource.get("files", {})
    if not isinstance(files, dict) or len(files) > 128:
        raise ValueError("Skill attachments must contain at most 128 files")
    result, total = {}, 0
    for name, data in files.items():
        if not isinstance(name, str) or not name or "\\" in name or PurePosixPath(name).is_absolute() or ".." in PurePosixPath(name).parts or ".git" in PurePosixPath(name).parts or name == "SKILL.md":
            raise ValueError("Skill attachment path escapes its directory")
        if not isinstance(data, str):
            raise ValueError("Skill attachment must be Base64")
        try:
            raw = base64.b64decode(data, validate=True)
        except ValueError:
            raise ValueError("Invalid skill attachment encoding") from None
        total += len(raw)
        if total > 4 * 1024 * 1024:
            raise ValueError("Skill attachments exceed 4 MiB")
        result[name] = raw
    return result
