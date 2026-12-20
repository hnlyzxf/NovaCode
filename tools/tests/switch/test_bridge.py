#!/usr/bin/env python3
import http.client
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import time
import unittest

REPO = Path(__file__).resolve().parents[3]


@unittest.skipIf(os.name == "nt", "CLI bridge uses POSIX fcntl")
class BridgeConfigurationTest(unittest.TestCase):
    def test_authenticated_bridge_can_read_and_modify_shared_configuration(self):
        with tempfile.TemporaryDirectory() as directory:
            home = Path(directory)
            token = "bridge-test-token-" + "x" * 32
            token_file = home / "token"
            token_file.write_text(token)
            env = dict(os.environ, HOME=str(home), NOVACODE_SWITCH_HOME=str(home / "switch"), NOVACODE_BRIDGE_IDLE_EXIT_SEC="1")
            env.pop("XDG_CONFIG_HOME", None)
            script = """import json
import sys
from pathlib import Path
sys.path[:0]=sys.argv[1:3]
from novacode_cli import server
from novacode_core.cli_manager import CliManager
import time
CliManager._check=lambda self,job: time.sleep(3)
original=server.ThreadingHTTPServer
def bind(*args,**kwargs):
    result=original(*args,**kwargs)
    Path(sys.argv[5]).write_text(json.dumps({"port":result.server_address[1]}))
    return result
server.ThreadingHTTPServer=bind
server.serve(0,sys.argv[3],sys.argv[4])
"""
            endpoint_file = home / "endpoint.json"
            process = subprocess.Popen([sys.executable, "-c", script,
                str(REPO / "apps/android/app/src/main/assets/cli_bridge"), str(REPO / "backend/core"),
                str(token_file), str(home / "sessions"), str(endpoint_file)], env=env, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
            try:
                deadline = time.monotonic() + 15
                while not endpoint_file.exists() and process.poll() is None and time.monotonic() < deadline:
                    time.sleep(.05)
                if not endpoint_file.exists():
                    process.terminate()
                    stdout, stderr = process.communicate(timeout=5)
                    self.fail("Bridge failed to start: " + stdout + stderr)
                endpoint = json.loads(endpoint_file.read_text())
                port = endpoint["port"]

                def request(method, path, body=None, authenticated=True):
                    connection = http.client.HTTPConnection("127.0.0.1", port, timeout=5)
                    headers = {"Content-Type": "application/json"}
                    if authenticated:
                        headers["Authorization"] = "Bearer " + token
                    connection.request(method, path, json.dumps(body) if body is not None else None, headers)
                    response = connection.getresponse()
                    status, value = response.status, json.loads(response.read())
                    connection.close()
                    return status, value

                self.assertEqual(request("GET", "/switch/state", authenticated=False)[0], 401)
                self.assertEqual(request("GET", "/switch/state")[1]["version"], 1)
                profile = {"id": "test", "cli": "claude", "name": "Test", "baseUrl": "https://example.test", "model": "test", "apiKey": "test-key"}
                self.assertEqual(request("POST", "/switch/providers/save", profile)[0], 200)
                self.assertEqual(request("POST", "/switch/providers/activate", {"id": "test"})[0], 200)
                self.assertEqual(json.loads((home / ".claude/settings.json").read_text())["env"]["ANTHROPIC_AUTH_TOKEN"], "test-key")
                self.assertEqual(request("GET", "/switch/clis", authenticated=False)[0], 401)
                result = request("POST", "/switch/clis/action", {"cli": "codex", "action": "check", "requestId": "a" * 32})
                self.assertEqual(result[0], 200)
                self.assertTrue(result[1]["busy"])
                time.sleep(2)
                self.assertIsNone(process.poll(), "Active CLI job must protect the bridge from idle shutdown")
                self.assertTrue(request("GET", "/switch/clis")[1]["busy"])
                deadline = time.monotonic() + 5
                while time.monotonic() < deadline:
                    value = request("GET", "/switch/clis")[1]
                    if value["jobs"][0]["status"] == "succeeded":
                        break
                    time.sleep(.1)
                self.assertEqual(value["jobs"][0]["status"], "succeeded")
            finally:
                if process.poll() is None:
                    process.terminate()
                try:
                    process.communicate(timeout=5)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.communicate(timeout=5)


if __name__ == "__main__":
    unittest.main()
