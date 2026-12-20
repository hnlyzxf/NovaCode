import base64
from pathlib import Path, PurePosixPath
import os
import subprocess
import tempfile
from urllib.parse import urlsplit


def fetch_skill(source, cli, environ=None):
    if not isinstance(source, dict):
        raise ValueError("Skill source must be an object")
    url = source.get("repository", "")
    parsed = urlsplit(url)
    if parsed.scheme != "https" or not parsed.hostname or parsed.username or parsed.password or parsed.query or parsed.fragment:
        raise ValueError("Skill repository must be a public HTTPS Git URL")
    revision = source.get("ref", "HEAD") or "HEAD"
    if not isinstance(revision, str) or revision.startswith("-") or len(revision) > 200 or any(ord(char) < 32 for char in revision):
        raise ValueError("Invalid Git reference")
    relative = source.get("path", "")
    if not isinstance(relative, str) or "\\" in relative or PurePosixPath(relative).is_absolute() or ".." in PurePosixPath(relative).parts:
        raise ValueError("Skill path must remain inside the repository")
    env = dict(os.environ if environ is None else environ)
    env.update(GIT_TERMINAL_PROMPT="0", GIT_CONFIG_NOSYSTEM="1")
    with tempfile.TemporaryDirectory(prefix="novacode-skill-") as temp:
        repo = Path(temp) / "repo"
        commands = [["git", "init", "--quiet", str(repo)],
                    ["git", "-C", str(repo), "-c", "core.hooksPath=/dev/null", "fetch", "--depth=1", "--no-tags", "--", url, revision],
                    ["git", "-C", str(repo), "-c", "core.hooksPath=/dev/null", "checkout", "--detach", "FETCH_HEAD"]]
        for command in commands:
            result = subprocess.run(command, env=env, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=90)
            if result.returncode:
                raise ValueError("Unable to fetch the skill repository or reference")
        commit = subprocess.check_output(["git", "-C", str(repo), "rev-parse", "HEAD"], env=env, timeout=10).decode().strip()
        directory = repo / relative
        if not directory.is_dir() or any(part.is_symlink() for part in (directory, *directory.parents) if part.is_relative_to(repo)):
            raise ValueError("Skill directory is missing or is a symbolic link")
        skill = directory / "SKILL.md"
        if not skill.is_file() or skill.is_symlink():
            raise ValueError("Selected directory must contain SKILL.md")
        files, total = {}, 0
        for file in directory.rglob("*"):
            if ".git" in file.relative_to(directory).parts:
                continue
            if file.is_symlink():
                raise ValueError("Repository skills cannot contain symbolic links")
            if not file.is_file() or file == skill:
                continue
            if file.stat().st_size + total > 4 * 1024 * 1024:
                raise ValueError("Skill attachments exceed 4 MiB")
            raw = file.read_bytes()
            total += len(raw)
            if len(files) >= 128 or total > 4 * 1024 * 1024:
                raise ValueError("Skill attachments exceed 128 files or 4 MiB")
            files[file.relative_to(directory).as_posix()] = base64.b64encode(raw).decode()
        return {"cli": cli, "kind": "skill", "name": directory.name, "content": skill.read_text("utf-8"), "files": files,
                "source": {"repository": url, "ref": revision, "path": relative, "commit": commit}}
