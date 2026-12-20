import json
import os
import queue
import signal
import subprocess
import threading
import time
from urllib.request import Request, urlopen


def test_mcp(spec, environ=None):
    if not isinstance(spec, dict) or not (spec.get("command") or spec.get("url")):
        raise ValueError("MCP requires a command or URL")
    request = {"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {
        "protocolVersion": "2025-03-26", "capabilities": {}, "clientInfo": {"name": "NovaCode", "version": "1.3.0"}}}
    if spec.get("url"):
        from urllib.parse import urlsplit
        parsed = urlsplit(spec["url"])
        if parsed.scheme not in ("https", "http") or not parsed.hostname or parsed.username or parsed.password:
            raise ValueError("Invalid MCP URL")
        headers = {"Content-Type": "application/json", "Accept": "application/json, text/event-stream", **spec.get("headers", {})}
        with urlopen(Request(spec["url"], data=json.dumps(request).encode(), headers=headers), timeout=10) as response:
            if "text/event-stream" in response.headers.get("Content-Type", ""):
                deadline, total, event, reply = time.monotonic() + 10, 0, [], {}
                while time.monotonic() < deadline:
                    raw = response.readline(1024 * 1024 + 1)
                    if not raw:
                        break
                    total += len(raw)
                    if total > 1024 * 1024:
                        raise ValueError("MCP response exceeds 1 MiB")
                    line = raw.decode("utf-8").rstrip("\r\n")
                    if line.startswith("data:"):
                        event.append(line[5:].strip())
                    elif not line and event:
                        item = json.loads("\n".join(event))
                        event = []
                        if isinstance(item, dict) and item.get("id") == 1:
                            reply = item
                            break
            else:
                raw = response.read(1024 * 1024 + 1)
                if len(raw) > 1024 * 1024:
                    raise ValueError("MCP response exceeds 1 MiB")
                reply = json.loads(raw)
        if not isinstance(reply, dict):
            raise ValueError("Invalid MCP initialization response")
    else:
        command, args = spec.get("command"), spec.get("args", [])
        if not isinstance(command, str) or not command or not isinstance(args, list) or not all(isinstance(arg, str) for arg in args):
            raise ValueError("Invalid MCP command or arguments")
        env = dict(os.environ if environ is None else environ)
        env.update(spec.get("env", {}))
        process = subprocess.Popen([command, *args], stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                                   stderr=subprocess.DEVNULL, env=env, start_new_session=True)
        messages = queue.Queue(maxsize=16)
        def read():
            try:
                for _ in range(100):
                    line = process.stdout.readline(1024 * 1024 + 1)
                    if not line or len(line) > 1024 * 1024:
                        break
                    try:
                        value = json.loads(line)
                        if isinstance(value, dict):
                            messages.put(value, timeout=0.1)
                    except (ValueError, queue.Full):
                        pass
            finally:
                try:
                    messages.put(None, timeout=0.1)
                except queue.Full:
                    pass
        thread = threading.Thread(target=read, daemon=True)
        thread.start()
        reply = {}
        try:
            process.stdin.write((json.dumps(request) + "\n").encode())
            process.stdin.flush()
            deadline = time.monotonic() + 10
            while time.monotonic() < deadline:
                item = messages.get(timeout=max(0.01, deadline - time.monotonic()))
                if item is None:
                    break
                if item.get("id") == 1:
                    reply = item
                    break
        except queue.Empty:
            raise ValueError("MCP initialization timed out") from None
        finally:
            if process.poll() is None:
                if os.name == "posix":
                    os.killpg(process.pid, signal.SIGTERM)
                else:
                    process.terminate()
            try:
                process.wait(timeout=2)
            except subprocess.TimeoutExpired:
                if os.name == "posix":
                    os.killpg(process.pid, signal.SIGKILL)
                else:
                    process.kill()
                process.wait()
            process.stdin.close()
            process.stdout.close()
    result = reply.get("result", {})
    if reply.get("error") or not isinstance(result, dict) or not result.get("protocolVersion") or not result.get("serverInfo"):
        raise ValueError("MCP server did not accept initialization")
    info = result["serverInfo"]
    return {"connected": True, "server": str(info.get("name", ""))[:200], "version": str(info.get("version", ""))[:200],
            "protocolVersion": result["protocolVersion"]}
