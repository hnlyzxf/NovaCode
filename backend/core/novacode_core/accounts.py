import copy
import json
import os
import re
import signal
import subprocess
import threading
import time


COMMANDS = {"codex": ["login", "--device-auth"], "claude": ["auth", "login"], "gemini": [], "opencode": ["auth", "login"]}
ANSI = re.compile(r"\x1b(?:\[[0-?]*[ -/]*[@-~]|\][^\x07]*(?:\x07|\x1b\\))")


class AccountManager:
    def __init__(self, service):
        self.service = service
        self.lock = threading.RLock()
        self.jobs = {}

    def _binary(self, cli):
        if cli not in COMMANDS:
            raise ValueError("Unsupported official account")
        manager = self.service.cli_manager()
        row = next(row for row in manager.view()["clis"] if row["id"] == cli)
        binary = row.get("managedPath") if row.get("healthy") else row.get("externalPath")
        if not binary:
            raise ValueError("Install or repair the CLI first")
        return binary

    def _credentials(self, cli):
        adapters = self.service.adapters
        return {"codex": adapters.codex / "auth.json", "claude": adapters.claude / ".credentials.json",
                "gemini": adapters.gemini / "oauth_creds.json", "opencode": self.service.home / ".local/share/opencode/auth.json"}[cli]

    def view(self):
        rows = []
        for cli in COMMANDS:
            file = self._credentials(cli)
            present = False
            try:
                value = json.loads(file.read_text("utf-8")) if file.is_file() else {}
                if cli == "codex":
                    present = bool(value.get("tokens", {}).get("access_token"))
                elif cli == "claude":
                    present = bool(value.get("claudeAiOauth", {}).get("accessToken"))
                elif cli == "gemini":
                    present = bool(value.get("refresh_token") or value.get("access_token"))
                else:
                    present = any(isinstance(item, dict) and item.get("type") == "oauth" for item in value.values())
            except (OSError, ValueError, AttributeError):
                pass
            with self.lock:
                job = copy.deepcopy({key: value for key, value in self.jobs.get(cli, {}).items() if key not in ("pid", "fd", "_active")})
            rows.append({"cli": cli, "credentialsPresent": present, "status": "credentials_present" if present else "signed_out", "job": job})
        return {"accounts": rows}

    def has_active_jobs(self):
        with self.lock:
            return any(job.get("status") == "running" or job.get("_active") for job in self.jobs.values())

    def _stop(self, cli, status="cancelled"):
        with self.lock:
            job = self.jobs.get(cli)
            if not job or job.get("status") != "running":
                return
            pid = job.get("pid")
            if pid:
                try:
                    if os.name == "posix":
                        os.killpg(pid, signal.SIGTERM)
                    else:
                        os.kill(pid, signal.SIGTERM)
                except ProcessLookupError:
                    pass
            job["status"] = status

    def dispatch(self, method, path, payload):
        if method == "GET" and path == "/switch/accounts":
            return self.view()
        cli = payload.get("cli")
        if cli not in COMMANDS or method != "POST":
            raise ValueError("Unsupported account request")
        if path == "/switch/accounts/cancel":
            self._stop(cli)
        elif path == "/switch/accounts/input":
            value = payload.get("input", "")
            if not isinstance(value, str) or len(value) > 8192:
                raise ValueError("Invalid login input")
            with self.lock:
                job = self.jobs.get(cli, {})
                if job.get("status") != "running" or "fd" not in job:
                    raise ValueError("No interactive login is running")
                os.write(job["fd"], (value + "\n").encode())
        elif path == "/switch/accounts/login":
            if self.has_active_jobs():
                raise ValueError("Finish or cancel the current login first")
            if os.name != "posix":
                raise ValueError("Official interactive login requires Linux")
            binary = self._binary(cli)
            with self.lock:
                if self.has_active_jobs():
                    raise ValueError("Finish or cancel the current login first")
                self.service.prepare_official(cli)
                job = {"status": "running", "log": "", "started": time.time(), "_active": True}
                self.jobs[cli] = job
                threading.Thread(target=self._login, args=(cli, binary, job), daemon=True).start()
        elif path == "/switch/accounts/logout":
            self._stop(cli)
            with self.lock:
                if self.jobs.get(cli, {}).get("_active"):
                    raise ValueError("Login is stopping; wait a moment before signing out")
            if cli in ("codex", "claude", "opencode"):
                args = {"codex": ["logout"], "claude": ["auth", "logout"], "opencode": ["auth", "logout"]}[cli]
                result = subprocess.run([self._binary(cli), *args], env=self._env(), cwd=self.service.home,
                                        stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=30)
                if result.returncode:
                    raise ValueError("Official CLI could not sign out; retry in the terminal")
            else:
                path = self._credentials(cli)
                if path.is_symlink():
                    raise ValueError("Credential file cannot be a symbolic link")
                path.unlink(missing_ok=True)
            with self.lock:
                self.jobs.pop(cli, None)
        else:
            raise ValueError("Unknown account endpoint")
        return self.view()

    def _env(self):
        env = self.service.cli_manager()._process_env()
        for key in ("ANTHROPIC_AUTH_TOKEN", "ANTHROPIC_API_KEY", "ANTHROPIC_BASE_URL", "OPENAI_API_KEY", "OPENAI_BASE_URL",
                    "GEMINI_API_KEY", "GOOGLE_API_KEY", "GOOGLE_GEMINI_BASE_URL", "GOOGLE_GENAI_USE_VERTEXAI"):
            env.pop(key, None)
        env.update(HOME=str(self.service.home), TERM="xterm-256color", NO_BROWSER="true", CI="")
        return env

    def _login(self, cli, binary, job):
        import pty
        import select
        master = slave = -1
        process = None
        try:
            with self.lock:
                if job["status"] != "running":
                    return
            master, slave = pty.openpty()
            process = subprocess.Popen([binary, *COMMANDS[cli]], stdin=slave, stdout=slave, stderr=slave,
                                       cwd=self.service.home, env=self._env(), start_new_session=True)
            os.close(slave)
            slave = -1
            with self.lock:
                job.update(pid=process.pid, fd=master)
                cancelled = job["status"] != "running"
            if cancelled:
                os.killpg(process.pid, signal.SIGTERM)
            deadline = time.monotonic() + 600
            while True:
                with self.lock:
                    running = job["status"] == "running"
                if not running:
                    break
                if time.monotonic() > deadline:
                    self._stop(cli, "timed_out")
                    break
                ready = select.select([master], [], [], 0.2)[0]
                if ready:
                    try:
                        data = os.read(master, 8192)
                    except OSError:
                        break
                    if not data:
                        break
                    text = ANSI.sub("", data.decode("utf-8", "replace")).replace("\r", "\n")
                    text = self.service.cli_manager()._redact(text)
                    with self.lock:
                        job["log"] = (job["log"] + text)[-32768:]
                elif process.poll() is not None:
                    break
            if process.poll() is None:
                try:
                    os.killpg(process.pid, signal.SIGTERM)
                    process.wait(timeout=3)
                except subprocess.TimeoutExpired:
                    os.killpg(process.pid, signal.SIGKILL)
                    process.wait()
            with self.lock:
                if job["status"] == "running":
                    job["status"] = "completed" if process.returncode == 0 else "failed"
        except Exception:
            if process is not None and process.poll() is None:
                os.killpg(process.pid, signal.SIGKILL)
                process.wait()
            with self.lock:
                if job["status"] == "running":
                    job.update(status="failed", log="Unable to start the official CLI login")
        finally:
            if master >= 0:
                os.close(master)
            if slave >= 0:
                os.close(slave)
            with self.lock:
                job.pop("fd", None)
                job.pop("pid", None)
                job["_active"] = False
