#!/usr/bin/env python3
"""A small ntfy-compatible mailbox for a phone that cannot be reached directly.

The phone polls GET /<topic>/json and posts results to POST /<topic>.
An assistant does the same from any network. No account.

This is the same protocol as https://ntfy.sh . Use that public server
in the app unless you want to run this yourself.
"""

import json
import os
import time
import uuid
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, unquote, urlparse

TOPICS = {}
SHOTS = os.environ.get("PHONE_AGENT_SHOTS", "/tmp/phone-agent-shots")
os.makedirs(SHOTS, exist_ok=True)


def filter_since(messages, since):
    if since in ("", "all"):
        return messages
    if since.isdigit() and len(since) >= 10:
        stamp = int(since)
        return [m for m in messages if m["time"] >= stamp]
    ids = [m["id"] for m in messages]
    if since not in ids:
        return messages
    return messages[ids.index(since) + 1 :]


class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        parsed = urlparse(self.path)
        parts = [unquote(p) for p in parsed.path.split("/") if p]
        if len(parts) == 2 and parts[1] == "json":
            since = parse_qs(parsed.query).get("since", ["all"])[0]
            body = "".join(
                json.dumps(m) + "\n" for m in filter_since(TOPICS.get(parts[0], []), since)
            ).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/x-ndjson")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        self.send_error(404)

    def do_POST(self):
        self._store()

    def do_PUT(self):
        self._store()

    def _store(self):
        topic = unquote(urlparse(self.path).path.strip("/").split("/")[0])
        length = int(self.headers.get("Content-Length", "0"))
        raw = self.rfile.read(length) if length else b""
        title = self.headers.get("Title") or self.headers.get("X-Title") or ""
        filename = self.headers.get("Filename") or ""
        ctype = self.headers.get("Content-Type") or ""
        mid = uuid.uuid4().hex[:12]
        message = raw.decode("utf-8", "replace")
        if filename or ctype.startswith("image/"):
            name = filename or "shot.jpg"
            path = os.path.join(SHOTS, f"{mid}-{name}")
            with open(path, "wb") as handle:
                handle.write(raw)
            message = path
        item = {
            "id": mid,
            "time": int(time.time()),
            "event": "message",
            "topic": topic,
            "message": message,
            "title": title,
        }
        TOPICS.setdefault(topic, []).append(item)
        body = json.dumps(item).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, fmt, *args):
        print("%s - %s" % (self.address_string(), fmt % args))


def main():
    port = int(os.environ.get("PORT", "8787"))
    server = ThreadingHTTPServer(("0.0.0.0", port), Handler)
    print(f"mailbox on :{port}")
    server.serve_forever()


if __name__ == "__main__":
    main()
