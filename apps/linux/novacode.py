#!/usr/bin/env python3
import argparse
import json
from pathlib import Path
import sys
import webbrowser

REPO = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(REPO / "backend/core"))

from novacode_core.service import SwitchService
from novacode_core.web import create_server


def main():
    parser = argparse.ArgumentParser(description="NovaCode Linux · CLI configuration manager")
    parser.add_argument("--home", type=Path, help="CLI user home (defaults to current user)")
    parser.add_argument("--data-dir", type=Path, help="Private NovaCode configuration directory")
    commands = parser.add_subparsers(dest="command")
    serve = commands.add_parser("serve", help="Start the local Web interface")
    serve.add_argument("--port", type=int, default=0)
    serve.add_argument("--no-browser", action="store_true")
    commands.add_parser("status", help="Print state without provider API keys")
    export = commands.add_parser("export", help="Export providers and resources including secrets")
    export.add_argument("output", type=Path)
    import_command = commands.add_parser("import", help="Import a NovaCode configuration export")
    import_command.add_argument("input", type=Path)
    args = parser.parse_args()
    service = SwitchService(args.home, args.data_dir, environ={} if args.home else None)
    if args.command == "status":
        print(json.dumps(service.view(), ensure_ascii=False, indent=2))
    elif args.command == "export":
        from novacode_core.storage import atomic_write
        data = service.dispatch("POST", "/switch/export", {})["data"]
        if args.output.exists():
            parser.error("Output already exists; choose a new export path")
        atomic_write(args.output, (json.dumps(data, ensure_ascii=False, indent=2) + "\n").encode())
        print("Exported private configuration:", args.output)
    elif args.command == "import":
        service.dispatch("POST", "/switch/import", {"data": json.loads(args.input.read_text("utf-8"))})
        print("Imported; enable providers and resources in the interface")
    else:
        server = create_server(service, getattr(args, "port", 0))
        url = f"http://127.0.0.1:{server.server_address[1]}/#{server.novacode_token}"
        print("NovaCode is running. Open this private local URL:\n" + url, flush=True)
        if not getattr(args, "no_browser", False):
            webbrowser.open(url)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass
        finally:
            server.server_close()


if __name__ == "__main__":
    main()
