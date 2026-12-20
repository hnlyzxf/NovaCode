import copy
import json
import os
from pathlib import Path
import queue
import re
import shlex
import shutil
import signal
import subprocess
import threading
import time
from urllib.parse import quote
from urllib.request import Request, urlopen
import uuid

from .storage import atomic_write


CATALOG = [
    ("codex", "Codex", "codex", "@openai/codex", "https://github.com/openai/codex"),
    ("claude", "Claude Code", "claude", "@anthropic-ai/claude-code", "https://code.claude.com/docs/en/setup"),
    ("gemini", "Gemini CLI", "gemini", "@google/gemini-cli", "https://github.com/google-gemini/gemini-cli"),
    ("opencode", "OpenCode", "opencode", "opencode-ai", "https://opencode.ai/docs/"),
    ("pi", "pi", "pi", "@mariozechner/pi-coding-agent", "https://github.com/badlogic/pi-mono"),
    ("dsh", "DeepSeek Harness", "dsh", "@deepseek-ai/dsh", "https://github.com/deepseek-ai/DeepSeek-Harness"),
    ("kimi", "Kimi Code", "kimi", "@moonshot-ai/kimi-code", "https://github.com/MoonshotAI/kimi-code"),
    ("qoder", "Qoder CLI", "qoder", "@qoder-ai/qodercli", "https://docs.qoder.com/cli/quick-start"),
    ("codebuddy", "CodeBuddy Code", "codebuddy", "@tencent-ai/codebuddy-code", "https://www.codebuddy.ai/docs/cli"),
    ("antigravity", "Antigravity", "agy", "", "https://antigravity.google/docs/getting-started"),
    ("grok", "Grok Build", "grok", "", "https://github.com/xai-org/grok-build"),
]
REGISTRY = "https://registry.npmjs.org"
INSTALLERS = {"antigravity": "https://antigravity.google/cli/install.sh", "grok": "https://x.ai/cli/install.sh"}
NOTES = {
    "opencode": "Android 会话适配需要 OpenCode 2.x 原生 API；其他版本仅可用于终端。",
    "antigravity": "安装 agy CLI；Android 会话还需要匹配的官方 ACP server/localharness 组件。",
    "dsh": "Android ACP 适配支持 DSH 0.2.x / 0.3.x。安装器会严格检查 Node.js 要求。",
}
ACTIVE = {"queued", "running"}
JOB_ID = re.compile(r"^[a-f0-9]{32}$")


def read_object(path):
    if path.is_symlink():
        raise ValueError("Managed metadata cannot be a symbolic link")
    return json.loads(path.read_text("utf-8")) if path.is_file() else {}


def write_object(path, value):
    atomic_write(path, (json.dumps(value, ensure_ascii=False) + "\n").encode())


def acquire_lock(path):
    stream = path.open("a+b")
    try:
        if os.name == "nt":
            import msvcrt
            stream.seek(0)
            stream.write(b"0")
            stream.flush()
            stream.seek(0)
            msvcrt.locking(stream.fileno(), msvcrt.LK_NBLCK, 1)
        else:
            import fcntl
            fcntl.flock(stream.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
        return stream
    except OSError:
        stream.close()
        return None


def release_lock(stream):
    if os.name == "nt":
        import msvcrt
        stream.seek(0)
        msvcrt.locking(stream.fileno(), msvcrt.LK_UNLCK, 1)
    else:
        import fcntl
        fcntl.flock(stream.fileno(), fcntl.LOCK_UN)
    stream.close()


class CliManager:
    def __init__(self, home, environ=None):
        self.home = Path(home).resolve()
        self.environ = dict(os.environ if environ is None else environ)
        self.root = self.home / ".local/share/novacode/clis"
        self.bin = self.root.parent / "bin"
        for path in (self.root, self.bin, self.root / "jobs"):
            self._safe(path)
            path.mkdir(parents=True, exist_ok=True)
            os.chmod(path, 0o700)
        self.lock = threading.RLock()
        self.thread = None
        self.node_version = ""
        self.install_supported = os.name == "posix"
        self._recover_if_idle()

    def _safe(self, path):
        path = Path(path)
        if not path.is_relative_to(self.home):
            raise ValueError("Managed path is outside user home")
        for ancestor in (path, *path.parents):
            if ancestor == self.home:
                break
            if ancestor.is_symlink():
                raise ValueError("Managed directories cannot be symbolic links")
        return path

    def _entry(self, cli):
        for row in CATALOG:
            if row[0] == cli:
                return row
        raise ValueError("Unsupported CLI")

    def _external_binary(self, binary):
        entries = [entry for entry in self.environ.get("PATH", "").split(os.pathsep) if entry and Path(entry) != self.bin]
        entries.extend(str(self.home / relative) for relative in (".local/share/pnpm/bin", ".local/bin", ".kimi-code/bin",
                       ".opencode/bin", ".grok/bin", ".qoder/bin", ".codebuddy/bin", ".cargo/bin", ".bun/bin"))
        return shutil.which(binary, path=os.pathsep.join(entries))

    def _layout(self, cli):
        row = self._entry(cli)
        directory = self._safe(self.root / cli)
        relative = "bin/" + row[2] if row[3] else "home/.grok/bin/grok" if cli == "grok" else "bin/agy"
        executable = directory / "current" / relative
        wrapper = self.bin / row[2]
        content = "#!/bin/sh\n# NovaCode managed CLI: " + cli + "\nexec " + shlex.quote(str(executable)) + ' "$@"\n'
        return directory, executable, wrapper, content.encode()

    def _owned(self, cli):
        directory, _, _, _ = self._layout(cli)
        owner = read_object(directory / "owner.json")
        if owner and owner != {"owner": "novacode", "cli": cli}:
            raise ValueError("CLI ownership does not match")
        return bool(owner)

    def _record(self, cli):
        directory, _, _, _ = self._layout(cli)
        if not self._owned(cli):
            return {}
        self._safe(directory / "current")
        return read_object(directory / "current/.novacode-install.json")

    def _check_wrapper(self, cli, allow_absent=True):
        _, _, wrapper, _ = self._layout(cli)
        if os.path.lexists(wrapper) and not self._launcher_matches(cli):
            raise ValueError("Managed launcher was replaced; resolve the conflict before changing this CLI")
        if not allow_absent and not os.path.lexists(wrapper):
            raise ValueError("Managed launcher is missing; upgrade to repair it")

    def _launcher_matches(self, cli):
        _, executable, wrapper, expected = self._layout(cli)
        if os.name == "posix":
            return wrapper.is_symlink() and os.readlink(wrapper) == str(executable)
        return wrapper.is_file() and not wrapper.is_symlink() and wrapper.read_bytes() == expected

    def _write_launcher(self, cli):
        _, executable, wrapper, expected = self._layout(cli)
        self._check_wrapper(cli)
        if os.name == "posix":
            temporary = self.bin / (".novacode-launcher-" + uuid.uuid4().hex)
            try:
                temporary.symlink_to(executable)
                os.replace(temporary, wrapper)
            finally:
                temporary.unlink(missing_ok=True)
        else:
            atomic_write(wrapper, expected)
            os.chmod(wrapper, 0o700)

    def _remove(self, path):
        path = self._safe(path)
        if path.exists():
            shutil.rmtree(path)

    def _jobs(self):
        paths = sorted((self.root / "jobs").glob("*.json"), key=lambda path: path.stat().st_mtime, reverse=True)
        return [read_object(path) for path in paths[:20]]

    def _recover(self):
        for row in CATALOG:
            cli = row[0]
            directory, _, wrapper, expected = self._layout(cli)
            if not self._owned(cli):
                continue
            pending = read_object(directory / "pending.json")
            if pending:
                try:
                    self._check_wrapper(cli)
                except ValueError:
                    continue
                current, previous = directory / "current", directory / "previous"
                if pending.get("action") == "uninstall":
                    if self._launcher_matches(cli):
                        wrapper.unlink()
                    self._remove(directory)
                    continue
                if not current.exists() and previous.exists():
                    self._safe(previous).rename(current)
                if current.exists():
                    self._write_launcher(cli)
                self._remove(previous)
                atomic_write(directory / "pending.json", None)
            for stage in directory.glob("stage-*"):
                if JOB_ID.fullmatch(stage.name.removeprefix("stage-")):
                    self._remove(stage)
        for job in self._jobs():
            if job.get("status") in ACTIVE:
                job.update(status="interrupted", finished=time.time(), error="Runtime stopped before the operation finished; inspect the installed state and retry")
                self._save_job(job)

    def _recover_if_idle(self):
        handle = acquire_lock(self._safe(self.root / "operation.lock"))
        if handle is not None:
            try:
                self._recover()
            finally:
                release_lock(handle)

    def has_active_jobs(self):
        with self.lock:
            if self.thread and self.thread.is_alive():
                return True
            handle = acquire_lock(self._safe(self.root / "operation.lock"))
            if handle is None:
                return True
            release_lock(handle)
            return False

    def view(self):
        with self.lock:
            latest = read_object(self.root / "latest.json")
            clis = []
            for cli, name, binary, package, docs in CATALOG:
                directory, executable, wrapper, expected = self._layout(cli)
                record = self._record(cli)
                managed = bool(record)
                path = self._external_binary(binary)
                launch_ok = managed and executable.is_file() and self._launcher_matches(cli)
                external = path if path and Path(path) != wrapper else ""
                clis.append({"id": cli, "name": name, "binary": binary, "package": package,
                             "source": "npm · " + package if package else INSTALLERS[cli], "docs": docs,
                             "managed": managed, "installed": managed or bool(external), "healthy": bool(launch_ok),
                             "version": record.get("version", "") or latest.get(cli, {}).get("installedVersion", ""),
                             "externalPath": external, "managedPath": str(executable) if managed else "",
                             "latestVersion": latest.get(cli, {}).get("version", ""),
                             "nodeRequired": latest.get(cli, {}).get("nodeRequired", ""),
                             "checkedAt": latest.get(cli, {}).get("checkedAt", 0), "note": NOTES.get(cli, ""),
                             "checkError": latest.get(cli, {}).get("error", "")})
            return {"clis": clis, "jobs": copy.deepcopy(self._jobs()), "busy": self.has_active_jobs(),
                    "nodeVersion": self.node_version, "managedBin": str(self.bin)}

    def dispatch(self, method, path, payload):
        if method == "GET" and path == "/switch/clis":
            self._recover_if_idle()
            return self.view()
        if method == "POST" and path == "/switch/clis/action":
            return self.start(payload)
        raise ValueError("Unknown CLI management endpoint")

    def start(self, payload):
        cli, action = payload.get("cli"), payload.get("action")
        self._entry(cli)
        if action not in {"install", "upgrade", "uninstall", "check"}:
            raise ValueError("Unsupported CLI action")
        job_id = payload.get("requestId", "")
        if not isinstance(job_id, str) or not JOB_ID.fullmatch(job_id):
            raise ValueError("A unique 32-character hexadecimal requestId is required")
        with self.lock:
            job_path = self.root / "jobs" / (job_id + ".json")
            existing = read_object(job_path)
            if existing:
                if (existing.get("cli"), existing.get("action")) != (cli, action):
                    raise ValueError("requestId already belongs to another operation")
                return self.view()
            handle = acquire_lock(self._safe(self.root / "operation.lock"))
            if handle is None:
                raise ValueError("Another CLI operation is running; wait for it to finish")
            try:
                self._recover()
                if action != "check":
                    self._check_wrapper(cli)
                managed = bool(self._record(cli))
                if action == "install" and managed:
                    raise ValueError("CLI is already managed; use upgrade")
                if action in {"upgrade", "uninstall"} and not managed:
                    raise ValueError("Only NovaCode-managed installations can be upgraded or uninstalled")
                if action != "check" and not self.install_supported:
                    raise ValueError("CLI installation runs in the Linux runtime")
                job = {"id": job_id, "cli": cli, "action": action, "status": "queued", "created": time.time(), "log": "", "error": ""}
                self._save_job(job)
                self.thread = threading.Thread(target=self._work, args=(job, handle), name="NovaCodeCliInstaller", daemon=False)
                self.thread.start()
            except BaseException:
                release_lock(handle)
                raise
            return self.view()

    def _save_job(self, job):
        write_object(self._safe(self.root / "jobs" / (job["id"] + ".json")), job)

    def _redact(self, value):
        value = re.sub(r"\x1b\[[0-?]*[ -/]*[@-~]", "", str(value))
        for key, secret in self.environ.items():
            if any(part in key.upper() for part in ("TOKEN", "PASSWORD", "SECRET", "API_KEY")) and len(secret) >= 6:
                value = value.replace(secret, "[redacted]")
        value = re.sub(r"(https?://)[^\s/@]+:[^\s/@]+@", r"\1[redacted]@", value)
        value = re.sub(r"(?i)((?:token|password|api[_-]?key|authorization)[\"']?\s*[:=]\s*)(?:(?:Bearer|Basic)\s+)?\S+", r"\1[redacted]", value)
        return value

    def _log(self, job, text):
        with self.lock:
            job["log"] = (job["log"] + self._redact(text))[-48000:]
            self._save_job(job)

    def _process_env(self, extra=None):
        allowed = {"PATH", "LANG", "LC_ALL", "TERM", "TMPDIR", "HTTP_PROXY", "HTTPS_PROXY", "ALL_PROXY", "NO_PROXY",
                   "http_proxy", "https_proxy", "all_proxy", "no_proxy", "SSL_CERT_FILE", "SSL_CERT_DIR", "NODE_EXTRA_CA_CERTS"}
        result = {key: value for key, value in self.environ.items() if key in allowed}
        result.update(HOME=str(self.home), CI="1", NO_COLOR="1")
        if extra:
            result.update(extra)
        return result

    def _run(self, job, args, env=None, timeout=900):
        self._log(job, "$ " + shlex.join(args) + "\n")
        output = queue.Queue(maxsize=128)
        process = subprocess.Popen(args, cwd=self.home, env=env or self._process_env(), stdin=subprocess.DEVNULL,
                                   stdout=subprocess.PIPE, stderr=subprocess.STDOUT, start_new_session=True)
        def read_output():
            try:
                while True:
                    chunk = process.stdout.read1(2048)
                    if not chunk:
                        break
                    output.put(chunk.decode("utf-8", "replace"))
            finally:
                process.stdout.close()
                output.put(None)
        reader = threading.Thread(target=read_output, daemon=True)
        reader.start()
        deadline, ended, captured, pending_output = time.monotonic() + timeout, False, "", ""
        try:
            while not ended or process.poll() is None:
                if time.monotonic() > deadline:
                    raise TimeoutError("CLI command timed out")
                try:
                    chunk = output.get(timeout=0.25)
                except queue.Empty:
                    continue
                if chunk is None:
                    ended = True
                    self._log(job, pending_output)
                    pending_output = ""
                else:
                    captured = (captured + chunk)[-16000:]
                    pending_output += chunk
                    complete, separator, tail = pending_output.rpartition("\n")
                    if separator:
                        self._log(job, complete + separator)
                        pending_output = tail
                    if len(pending_output) > 65536:
                        self._log(job, "[oversized output line omitted]\n")
                        pending_output = ""
            if process.returncode:
                raise ValueError("CLI command failed with exit code " + str(process.returncode))
            return captured.strip()
        finally:
            if process.poll() is None:
                try:
                    if os.name == "posix":
                        os.killpg(process.pid, signal.SIGTERM)
                    else:
                        process.terminate()
                    process.wait(timeout=3)
                except (OSError, subprocess.TimeoutExpired):
                    try:
                        if os.name == "posix":
                            os.killpg(process.pid, signal.SIGKILL)
                        else:
                            process.kill()
                    except OSError:
                        process.kill()
                    process.wait(timeout=5)

    def _fetch(self, url, limit=4 * 1024 * 1024):
        with urlopen(Request(url, headers={"User-Agent": "NovaCode-CLI-Manager", "Accept": "application/json"}), timeout=25) as response:
            if not response.geturl().startswith("https://"):
                raise ValueError("Installer sources must use HTTPS")
            data = response.read(limit + 1)
        if len(data) > limit:
            raise ValueError("Installer metadata exceeds size limit")
        return data

    def _metadata(self, package):
        data = json.loads(self._fetch(REGISTRY + "/" + quote(package, safe="") + "/latest"))
        version = data.get("version", "")
        if data.get("name") != package or not re.fullmatch(r"\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?", version):
            raise ValueError("Unexpected npm package metadata")
        return {"version": version, "nodeRequired": data.get("engines", {}).get("node", ""), "checkedAt": time.time()}

    def _version(self, output):
        match = re.search(r"(?<![\w.])v?(\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?)", output)
        return match.group(1) if match else self._redact(output).splitlines()[0][:200] if output else ""

    def _check(self, job):
        cli, _, binary, package, _ = self._entry(job["cli"])
        latest = read_object(self.root / "latest.json")
        result = {"checkedAt": time.time()}
        try:
            path = self._external_binary(binary)
            if path and not self._record(cli):
                result["installedVersion"] = self._version(self._run(job, [path, "--version"], timeout=15))
            if package:
                result.update(self._metadata(package))
                self._log(job, "Latest: " + result["version"] + "; Node.js: " + result["nodeRequired"] + "\n")
            else:
                self._log(job, "Official native installer resolves the current release at install/upgrade time.\n")
        except Exception as failure:
            result["error"] = self._redact(str(failure))
            raise
        finally:
            latest[cli] = result
            write_object(self.root / "latest.json", latest)

    def _install(self, job):
        cli, _, binary, package, _ = self._entry(job["cli"])
        directory, executable, wrapper, expected = self._layout(cli)
        if directory.exists() and not self._owned(cli):
            raise ValueError("Install directory already exists without NovaCode ownership")
        directory.mkdir(parents=True, exist_ok=True)
        write_object(directory / "owner.json", {"owner": "novacode", "cli": cli})
        stage = self._safe(directory / ("stage-" + job["id"]))
        stage.mkdir()
        try:
            if package:
                node = shutil.which("node", path=self.environ.get("PATH", ""))
                npm = shutil.which("npm", path=self.environ.get("PATH", ""))
                if not node or not npm:
                    raise ValueError("Node.js and npm are required; install/update them in the runtime environment")
                self.node_version = self._run(job, [node, "--version"], timeout=15)[:100]
                metadata = self._metadata(package)
                latest = read_object(self.root / "latest.json")
                latest[cli] = metadata
                write_object(self.root / "latest.json", latest)
                self._log(job, "Installing " + metadata["version"] + "; Node.js requirement: " + metadata["nodeRequired"] + "\n")
                self._run(job, [npm, "install", "--global", "--prefix", str(stage), "--registry", REGISTRY,
                               "--cache", str(self.root / "cache"), "--userconfig", "/dev/null", "--engine-strict",
                               "--no-audit", "--no-fund", package + "@" + metadata["version"]])
                version = read_object(stage / "lib/node_modules" / package / "package.json").get("version", "")
                if version != metadata["version"]:
                    raise ValueError("Installed package version does not match the requested release")
            else:
                shell = shutil.which("bash", path=self.environ.get("PATH", ""))
                if not shell:
                    raise ValueError("bash is required for the official native installer")
                installer = stage / "install.sh"
                atomic_write(installer, self._fetch(INSTALLERS[cli], 1024 * 1024))
                isolated_home = stage / "home"
                isolated_home.mkdir()
                native_bin = isolated_home / ".grok/bin" if cli == "grok" else stage / "bin"
                native_bin.mkdir(parents=True)
                env = self._process_env({"HOME": str(isolated_home), "XDG_CONFIG_HOME": str(isolated_home / ".config"),
                                         "PATH": str(native_bin) + os.pathsep + self.environ.get("PATH", ""),
                                         "GROK_BIN_DIR": str(native_bin), "GROK_CHANNEL": "stable"})
                args = [shell, str(installer)] + (["--dir", str(native_bin)] if cli == "antigravity" else [])
                self._run(job, args, env)
                version = self._version(self._run(job, [str(stage / executable.relative_to(directory / "current")), "--version"], env, timeout=20))
            candidate = stage / executable.relative_to(directory / "current")
            if not candidate.is_file() or not os.access(candidate, os.X_OK):
                raise ValueError("Installer did not produce an executable CLI")
            if package:
                self._run(job, [str(candidate), "--version"], timeout=20)
            write_object(stage / ".novacode-install.json", {"version": version, "installedAt": time.time(), "package": package})
            self._check_wrapper(cli)
            current, previous = directory / "current", directory / "previous"
            write_object(directory / "pending.json", {"action": "upgrade", "job": job["id"]})
            if current.exists():
                self._safe(current).rename(previous)
            try:
                stage.rename(current)
                self._write_launcher(cli)
                self._run(job, [str(executable), "--version"], timeout=20)
            except BaseException:
                self._remove(current)
                if previous.exists():
                    self._safe(previous).rename(current)
                elif self._launcher_matches(cli):
                    wrapper.unlink()
                raise
            self._remove(previous)
            atomic_write(directory / "pending.json", None)
            self._log(job, "Installed: " + version + "\nLauncher: " + str(wrapper) + "\n")
        finally:
            self._remove(stage)

    def _uninstall(self, job):
        cli = job["cli"]
        directory, _, wrapper, expected = self._layout(cli)
        if not self._record(cli):
            raise ValueError("No NovaCode-managed installation")
        self._check_wrapper(cli)
        write_object(directory / "pending.json", {"action": "uninstall", "job": job["id"]})
        if self._launcher_matches(cli):
            wrapper.unlink()
        self._remove(directory)
        self._log(job, "Removed NovaCode-managed program files. User configuration and external installations were preserved.\n")

    def _work(self, job, handle):
        try:
            with self.lock:
                job.update(status="running", started=time.time())
                self._save_job(job)
            if job["action"] == "check":
                self._check(job)
            elif job["action"] == "uninstall":
                self._uninstall(job)
            else:
                self._install(job)
            job["status"] = "succeeded"
        except Exception as failure:
            job.update(status="failed", error=self._redact(str(failure)))
            self._log(job, "\nERROR: " + job["error"] + "\n")
        finally:
            with self.lock:
                job["finished"] = time.time()
                self._save_job(job)
                paths = sorted((self.root / "jobs").glob("*.json"), key=lambda path: path.stat().st_mtime, reverse=True)
                for path in paths[20:]:
                    self._safe(path).unlink()
                release_lock(handle)
