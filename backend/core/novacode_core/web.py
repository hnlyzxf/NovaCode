import hmac
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import secrets
from urllib.parse import urlsplit


MAX_BODY = 8 * 1024 * 1024


def create_server(service, port=0):
    token = secrets.token_urlsafe(32)
    assets = Path(__file__).parent / "web"

    class Handler(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"

        def log_message(self, *args):
            pass

        def reply(self, status, body, content_type="application/json; charset=utf-8"):
            data = body if isinstance(body, bytes) else json.dumps(body, ensure_ascii=False).encode()
            self.send_response(status)
            self.send_header("Content-Type", content_type)
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Cache-Control", "no-store")
            self.send_header("X-Content-Type-Options", "nosniff")
            self.send_header("Referrer-Policy", "no-referrer")
            self.send_header("Content-Security-Policy", "default-src 'self'; script-src 'self'; style-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'")
            self.end_headers()
            try:
                self.wfile.write(data)
            except (BrokenPipeError, ConnectionResetError):
                pass

        def handle_request(self):
            self.connection.settimeout(15)
            path = urlsplit(self.path).path
            host = f"127.0.0.1:{self.server.server_address[1]}"
            origin = self.headers.get("Origin")
            if self.headers.get("Host") != host or origin not in (None, "http://" + host):
                self.close_connection = True
                self.reply(403, {"message": "Origin or host rejected"})
                return
            public = {"/": ("index.html", "text/html; charset=utf-8"),
                      "/app.js": ("app.js", "text/javascript; charset=utf-8"),
                      "/style.css": ("style.css", "text/css; charset=utf-8")}
            if self.command == "GET" and path in public:
                filename, content_type = public[path]
                self.reply(200, (assets / filename).read_bytes(), content_type)
                return
            if not hmac.compare_digest(self.headers.get("Authorization", "").encode(), ("Bearer " + token).encode()):
                self.close_connection = True
                self.reply(401, {"message": "Authentication required"})
                return
            if not path.startswith("/switch/"):
                self.reply(404, {"message": "Unknown endpoint"})
                return
            try:
                payload = None
                if self.command == "POST":
                    size = int(self.headers.get("Content-Length", "0"))
                    if self.headers.get("Transfer-Encoding") or not 0 < size <= MAX_BODY:
                        self.close_connection = True
                        self.reply(413, {"message": "Invalid body length"})
                        return
                    if self.headers.get_content_type() != "application/json":
                        self.close_connection = True
                        self.reply(415, {"message": "JSON content type required"})
                        return
                    payload = json.loads(self.rfile.read(size))
                self.reply(200, service.dispatch(self.command, path, payload))
            except (ValueError, OSError, TypeError, KeyError) as failure:
                self.reply(422, {"message": str(failure)})

        do_GET = handle_request
        do_POST = handle_request

    server = ThreadingHTTPServer(("127.0.0.1", port), Handler)
    server.daemon_threads = True
    server.novacode_token = token
    return server
