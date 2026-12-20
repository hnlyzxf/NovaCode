import json
import time
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, build_opener, HTTPRedirectHandler


class SameOriginRedirect(HTTPRedirectHandler):
    def redirect_request(self, request, fp, code, msg, headers, newurl):
        origin = lambda url: (urlsplit(url).scheme, urlsplit(url).hostname, urlsplit(url).port)
        if origin(request.full_url) != origin(newurl):
            raise ValueError("Model endpoint redirected to another origin")
        return super().redirect_request(request, fp, code, msg, headers, newurl)


def discover_models(payload):
    cli = payload.get("cli")
    protocol = payload.get("protocol") or {"claude": "anthropic", "gemini": "gemini", "codex": "openai", "opencode": "openai"}.get(cli)
    if protocol not in ("openai", "anthropic", "gemini"):
        raise ValueError("Unsupported model protocol")
    base = payload.get("baseUrl", "")
    key = payload.get("apiKey", "")
    if not isinstance(base, str) or not isinstance(key, str) or not key.strip():
        raise ValueError("Base URL and API key are required")
    parsed = urlsplit(base.strip())
    if parsed.scheme not in ("http", "https") or not parsed.hostname or parsed.username or parsed.password or parsed.query or parsed.fragment:
        raise ValueError("Expected an HTTP(S) base URL without credentials, query or fragment")
    if len(key) > 8192 or any(ord(char) < 32 for char in key):
        raise ValueError("Invalid API key")
    base = base.strip().rstrip("/")
    headers = {"Accept": "application/json", "User-Agent": "NovaCode/1.3"}
    if protocol == "gemini":
        headers["x-goog-api-key"] = key
        endpoint = base + ("/models" if parsed.path.rstrip("/").endswith(("/v1", "/v1beta")) else "/v1beta/models")
    elif protocol == "anthropic":
        headers.update({"x-api-key": key, "anthropic-version": "2023-06-01"})
        endpoint = base + ("/models" if parsed.path.rstrip("/").endswith("/v1") else "/v1/models")
    else:
        headers["Authorization"] = "Bearer " + key
        endpoint = base + ("/v1/models" if not parsed.path.rstrip("/") else "/models")
    opener = build_opener(SameOriginRedirect())
    deadline = time.monotonic() + 30
    models, seen_pages, cursor = {}, set(), ""
    for _ in range(20):
        params = {"pageSize": 1000} if protocol == "gemini" else {"limit": 1000} if protocol == "anthropic" else {}
        if cursor:
            params["pageToken" if protocol == "gemini" else "after_id"] = cursor
        url = endpoint + ("?" + urlencode(params) if params else "")
        try:
            remaining = deadline - time.monotonic()
            if remaining <= 0:
                raise ValueError("Model discovery timed out")
            with opener.open(Request(url, headers=headers), timeout=min(15, remaining)) as response:
                raw = response.read(4 * 1024 * 1024 + 1)
                if len(raw) > 4 * 1024 * 1024:
                    raise ValueError("Model response exceeds 4 MiB")
                data = json.loads(raw)
        except HTTPError as error:
            if error.code == 404 and protocol == "openai" and not endpoint.endswith("/v1/models"):
                endpoint = base + "/v1/models"
                continue
            raise ValueError("Model request returned HTTP " + str(error.code)) from None
        except (URLError, TimeoutError) as error:
            reason = getattr(error, "reason", error)
            detail = str(reason).strip()
            msg = "Unable to reach model endpoint" + (f": {detail}" if detail else "; check the address and connection")
            raise ValueError(msg) from None
        except (json.JSONDecodeError, UnicodeDecodeError):
            raise ValueError("Model endpoint did not return valid JSON") from None
        if not isinstance(data, dict):
            raise ValueError("Invalid model response")
        rows = data.get("models" if protocol == "gemini" else "data")
        if not isinstance(rows, list):
            raise ValueError("Model response is missing its model list")
        for row in rows:
            if not isinstance(row, dict):
                continue
            ident = row.get("name" if protocol == "gemini" else "id")
            if isinstance(ident, str) and ident.strip() and len(ident) <= 512:
                ident = ident.removeprefix("models/") if protocol == "gemini" else ident
                title = row.get("displayName") or row.get("display_name") or ident
                models[ident] = {"id": ident, "name": title if isinstance(title, str) else ident}
        cursor = data.get("nextPageToken", "") if protocol == "gemini" else data.get("last_id", "") if data.get("has_more") else ""
        if not cursor:
            return {"models": sorted(models.values(), key=lambda row: row["id"]), "protocol": protocol}
        if not isinstance(cursor, str) or cursor in seen_pages:
            raise ValueError("Model endpoint returned a repeated pagination token")
        seen_pages.add(cursor)
    raise ValueError("Model pagination exceeded 20 pages")
