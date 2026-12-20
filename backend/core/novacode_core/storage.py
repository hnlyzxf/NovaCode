import base64
import contextlib
import json
import os
from pathlib import Path
import tempfile
import threading
import time
import uuid

from .adapters import json_bytes


_LOCK = threading.RLock()


def atomic_write(path, content):
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    if path.is_symlink():
        raise ValueError("Refusing to replace a symbolic link")
    if content is None:
        path.unlink(missing_ok=True)
        return
    handle, temp = tempfile.mkstemp(prefix=".novacode-", dir=path.parent)
    try:
        with os.fdopen(handle, "wb") as stream:
            stream.write(content)
            stream.flush()
            os.fsync(stream.fileno())
        os.chmod(temp, 0o600)
        os.replace(temp, path)
    finally:
        Path(temp).unlink(missing_ok=True)


def snapshot(path):
    if path.is_symlink():
        raise ValueError("Symbolic links are not supported for managed files")
    return base64.b64encode(path.read_bytes()).decode() if path.exists() else None


def decode(value):
    return base64.b64decode(value, validate=True) if value is not None else None


class Storage:
    def __init__(self, directory):
        self.directory = Path(directory).resolve()
        self.directory.mkdir(parents=True, exist_ok=True)
        os.chmod(self.directory, 0o700)
        self.state_path = self.directory / "state.json"
        self.backups = self.directory / "backups"
        self.backups.mkdir(exist_ok=True)
        os.chmod(self.backups, 0o700)

    @contextlib.contextmanager
    def locked(self):
        with _LOCK, (self.directory / "write.lock").open("a+b") as stream:
            if os.name == "nt":
                import msvcrt
                stream.seek(0)
                stream.write(b"0")
                stream.flush()
                stream.seek(0)
                msvcrt.locking(stream.fileno(), msvcrt.LK_LOCK, 1)
            else:
                import fcntl
                fcntl.flock(stream.fileno(), fcntl.LOCK_EX)
            try:
                self.recover()
                yield
            finally:
                if os.name == "nt":
                    stream.seek(0)
                    msvcrt.locking(stream.fileno(), msvcrt.LK_UNLCK, 1)
                else:
                    fcntl.flock(stream.fileno(), fcntl.LOCK_UN)

    def read(self):
        if not self.state_path.exists():
            return {"version": 1, "providers": [], "resources": [], "active": {}}
        return json.loads(self.state_path.read_text("utf-8"))

    def recover(self):
        journal = self.directory / "pending.json"
        if journal.exists():
            operation = json.loads(journal.read_text("utf-8"))
            for row in reversed(operation["files"]):
                atomic_write(Path(row["path"]), decode(row["before"]))
            journal.unlink()

    def apply(self, changes, state, label):
        changes = {**changes, self.state_path: json_bytes(state)}
        rows = [{"path": str(path), "before": snapshot(path),
                 "after": base64.b64encode(content).decode() if content is not None else None}
                for path, content in changes.items()]
        record = {"id": uuid.uuid4().hex, "label": label, "created": time.time(), "files": rows}
        backup = self.backups / (record["id"] + ".json")
        atomic_write(backup, json_bytes(record))
        journal = self.directory / "pending.json"
        atomic_write(journal, json_bytes(record))
        try:
            for path, content in changes.items():
                atomic_write(path, content)
        except BaseException:
            self.recover()
            backup.unlink(missing_ok=True)
            raise
        journal.unlink()
        return record["id"]

    def list_backups(self):
        result = []
        for path in self.backups.glob("*.json"):
            record = json.loads(path.read_text("utf-8"))
            result.append({key: record[key] for key in ("id", "label", "created")})
        return sorted(result, key=lambda row: (row["created"], row["id"]), reverse=True)

    def restore(self, backup_id):
        if len(backup_id) != 32 or any(char not in "0123456789abcdef" for char in backup_id):
            raise ValueError("Invalid backup ID")
        record = json.loads((self.backups / (backup_id + ".json")).read_text("utf-8"))
        for row in record["files"]:
            if snapshot(Path(row["path"])) != row["after"]:
                raise ValueError("Files changed after this backup; restore newer changes first")
        changes = {Path(row["path"]): decode(row["before"]) for row in record["files"]}
        state_content = changes.pop(self.state_path, None)
        state = json.loads(state_content) if state_content else {"version": 1, "providers": [], "resources": [], "active": {}}
        return self.apply(changes, state, "Restore: " + record["label"])
