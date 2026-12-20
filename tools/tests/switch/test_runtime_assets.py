import contextlib
import io
import json
import os
from pathlib import Path
import posixpath
import subprocess
import sys
from types import SimpleNamespace
import unittest
from unittest.mock import patch

REPO = Path(__file__).resolve().parents[3]
RESOURCE = REPO / "apps/android/app/src/main/assets/runtime_scripts/listFiles.py"


class RuntimeAssetsTest(unittest.TestCase):
    def execute(self, target, entries=None, links=None):
        links = links or {}
        path = SimpleNamespace(**{name: getattr(posixpath, name) for name in ("normpath", "abspath", "dirname", "join", "isabs")})
        path.islink = lambda name: name in links
        path.realpath = lambda name: name
        path.isdir = lambda name: name.endswith("folder")
        module = SimpleNamespace(path=path, environ={"NOVACODE_LANG": "en"}, readlink=lambda name: links[name],
            scandir=lambda name: entries or [], lstat=lambda name: SimpleNamespace(st_size=5, st_mtime=12))
        output = io.StringIO()
        with patch.dict(sys.modules, {"os": module}), patch.object(sys, "argv", ["listFiles.py", target]), contextlib.redirect_stdout(output):
            exec(compile(RESOURCE.read_text(encoding="utf-8"), str(RESOURCE), "exec"), {})
        return json.loads(output.getvalue())

    def test_packaged_directory_script_imports_and_sorts_real_contract(self):
        entries = [SimpleNamespace(name="z.txt", path="/workspace/z.txt"), SimpleNamespace(name="folder", path="/workspace/folder"), SimpleNamespace(name="a.txt", path="/workspace/a.txt")]
        result = self.execute("/workspace", entries)
        self.assertEqual([row["name"] for row in result], ["folder", "a.txt", "z.txt"])
        self.assertTrue(result[0]["directory"])
        self.assertIsNone(result[0]["size"])
        self.assertEqual(result[1]["path"], "/workspace/a.txt")

    def test_pseudo_directory_and_symlink_escape_are_rejected(self):
        for target, links in (("/proc", {}), ("/workspace/link", {"/workspace/link": "/sys"})):
            with self.subTest(target=target), self.assertRaises(SystemExit) as failure:
                self.execute(target, links=links)
            self.assertIn("pseudo-filesystem", str(failure.exception))

    def test_empty_directory_returns_list(self):
        self.assertEqual(self.execute("/workspace"), [])

    def test_runtime_shell_assets_use_lf_and_bash_syntax(self):
        shell = REPO / "runtime/noroot/src/main/assets/runtime/shell"
        bash = Path("D:/Environment/Git/bin/bash.exe") if os.name == "nt" else Path("/bin/bash")
        for file in shell.glob("*.sh"):
            self.assertNotIn(b"\r\n", file.read_bytes())
            result = subprocess.run([str(bash), "-n", str(file)], capture_output=True, timeout=10)
            self.assertEqual(result.returncode, 0, result.stderr.decode())
