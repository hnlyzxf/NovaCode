#!/usr/bin/env python3
import argparse
import io
from pathlib import Path
import tarfile

REPO = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser(description="Package the NovaCode Linux configuration manager")
    parser.add_argument("--output", type=Path, default=REPO / "artifacts/linux/novacode-linux.tar.gz")
    args = parser.parse_args()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    paths = [REPO / "apps/linux/novacode", REPO / "apps/linux/novacode.py",
             REPO / "LICENSE", REPO / "NOTICE", REPO / "THIRD_PARTY_NOTICES.md", REPO / "doc/configuration.md"]
    paths.extend(path for path in (REPO / "backend/core/novacode_core").rglob("*")
                 if path.is_file() and path.suffix in (".py", ".html", ".js", ".css"))
    with tarfile.open(args.output, "w:gz") as archive:
        for path in sorted(paths):
            name = Path("novacode-linux") / path.relative_to(REPO)
            info = archive.gettarinfo(str(path), str(name).replace("\\", "/"))
            info.uid = info.gid = 0
            info.uname = info.gname = ""
            info.mode = 0o755 if path.name == "novacode" else 0o644
            data = path.read_bytes().replace(b"\r\n", b"\n")
            info.size = len(data)
            archive.addfile(info, io.BytesIO(data))
    print(args.output)


if __name__ == "__main__":
    main()
