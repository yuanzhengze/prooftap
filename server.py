#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""改稿台：在浏览器预览里改 HTML 文字，保存回原文件。只依赖 Python 3 标准库。"""

from __future__ import annotations

import html
import json
import os
import posixpath
import socket
import subprocess
import sys
import threading
import urllib.parse
import webbrowser
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer

APP_DIR = os.path.abspath(os.path.dirname(__file__))
WEB_DIR = os.path.join(APP_DIR, "web")
DEFAULT_ROOT = os.path.join(APP_DIR, "文稿")
HOST = "127.0.0.1"
SKIP_TAGS = {"script", "style", "textarea", "noscript", "template"}
HTML_EXTS = {".html", ".htm"}
MAX_UPLOAD = 20 * 1024 * 1024

state_lock = threading.Lock()
content_root = DEFAULT_ROOT


def set_root(path: str) -> str:
    global content_root
    path = os.path.abspath(path)
    if not os.path.isdir(path):
        raise ValueError("文件夹不存在")
    with state_lock:
        content_root = path
    return path


def current_root() -> str:
    with state_lock:
        return content_root


def safe_join(base: str, rel: str) -> str | None:
    rel = rel.replace("\\", "/").lstrip("/")
    if not rel or rel.startswith("../") or "/../" in ("/" + rel + "/"):
        return None
    path = os.path.abspath(os.path.join(base, rel))
    base = os.path.abspath(base)
    if path == base or path.startswith(base + os.sep):
        return path
    return None


def find_tag_end(raw: str, start: int) -> int:
    quote = None
    i = start + 1
    n = len(raw)
    while i < n:
        ch = raw[i]
        if quote:
            if ch == quote:
                quote = None
        elif ch in ("\"", "'"):
            quote = ch
        elif ch == ">":
            return i
        i += 1
    return n - 1


def tag_info(tag_src: str) -> tuple[str, bool, bool]:
    inner = tag_src[1:-1].strip()
    if not inner or inner[0] in "!?":
        return "", False, False
    closing = inner.startswith("/")
    if closing:
        inner = inner[1:].lstrip()
    name = []
    for ch in inner:
        if ch.isalnum() or ch in "-:":
            name.append(ch.lower())
        else:
            break
    self_closing = inner.endswith("/")
    return "".join(name), closing, self_closing


def scan_text_nodes(raw: str) -> list[tuple[int, int, str]]:
    """Return (start, end, decoded_text) for text nodes outside skipped tags."""
    spans: list[tuple[int, int, str]] = []
    i = 0
    n = len(raw)
    skip_tag = None
    skip_depth = 0
    while i < n:
        if raw.startswith("<!--", i):
            end = raw.find("-->", i + 4)
            i = n if end < 0 else end + 3
            continue
        if raw[i] == "<":
            end = find_tag_end(raw, i)
            tag_src = raw[i : end + 1]
            name, closing, self_closing = tag_info(tag_src)
            i = end + 1
            if skip_tag:
                if name == skip_tag:
                    if closing:
                        skip_depth -= 1
                        if skip_depth <= 0:
                            skip_tag = None
                            skip_depth = 0
                    elif not self_closing:
                        skip_depth += 1
                continue
            if name in SKIP_TAGS and not closing and not self_closing:
                skip_tag = name
                skip_depth = 1
            continue
        end = raw.find("<", i)
        if end < 0:
            end = n
        if skip_tag is None and end > i:
            raw_text = raw[i:end]
            spans.append((i, end, html.unescape(raw_text)))
        i = end
    return spans


def escape_text(text: str) -> str:
    return html.escape(text, quote=False)


def editable_spans(raw: str) -> list[tuple[int, int, str]]:
    return [span for span in scan_text_nodes(raw) if span[2].strip()]


def apply_text_edits(raw: str, texts: list[str]) -> str:
    spans = editable_spans(raw)
    if len(spans) != len(texts):
        raise ValueError("文字节点数量对不上")
    out = raw
    for (start, end, old), new in reversed(list(zip(spans, texts))):
        if old == new:
            continue
        out = out[:start] + escape_text(new) + out[end:]
    return out


def ensure_backup(path: str) -> None:
    bak = path + ".bak"
    if not os.path.exists(bak):
        with open(path, "rb") as src, open(bak, "wb") as dst:
            dst.write(src.read())


def list_html(root: str) -> list[dict]:
    items = []
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames[:] = [d for d in dirnames if not d.startswith(".") and d not in {"node_modules", "__pycache__"}]
        for name in filenames:
            if name.startswith("."):
                continue
            ext = os.path.splitext(name)[1].lower()
            if ext not in HTML_EXTS:
                continue
            full = os.path.join(dirpath, name)
            rel = os.path.relpath(full, root).replace(os.sep, "/")
            title = name
            try:
                with open(full, "r", encoding="utf-8", errors="replace") as f:
                    head = f.read(4000)
                low = head.lower()
                a = low.find("<title")
                if a >= 0:
                    b = head.find(">", a)
                    c = low.find("</title>", b)
                    if b >= 0 and c > b:
                        title = html.unescape(head[b + 1 : c]).strip() or name
            except OSError:
                pass
            items.append(
                {
                    "path": rel,
                    "name": name,
                    "title": title,
                    "mtime": int(os.path.getmtime(full)),
                }
            )
    items.sort(key=lambda x: x["path"].lower())
    return items


def choose_folder() -> str | None:
    if sys.platform == "darwin":
        script = 'POSIX path of (choose folder with prompt "选择放着 HTML 的文件夹")'
        proc = subprocess.run(
            ["osascript", "-e", script],
            capture_output=True,
            text=True,
        )
        if proc.returncode != 0:
            return None
        return proc.stdout.strip()
    if sys.platform.startswith("win"):
        ps = (
            "Add-Type -AssemblyName System.Windows.Forms; "
            "$d = New-Object System.Windows.Forms.FolderBrowserDialog; "
            "$d.Description = '选择放着 HTML 的文件夹'; "
            "if ($d.ShowDialog() -eq 'OK') { $d.SelectedPath }"
        )
        proc = subprocess.run(
            ["powershell", "-NoProfile", "-Command", ps],
            capture_output=True,
            text=True,
        )
        path = (proc.stdout or "").strip()
        return path or None
    # Linux: zenity if present
    proc = subprocess.run(
        ["zenity", "--file-selection", "--directory", "--title=选择放着 HTML 的文件夹"],
        capture_output=True,
        text=True,
    )
    if proc.returncode != 0:
        return None
    return proc.stdout.strip() or None


def pick_port(start: int = 8737) -> int:
    for port in range(start, start + 30):
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as sock:
            sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            try:
                sock.bind((HOST, port))
            except OSError:
                continue
            return port
    raise RuntimeError("找不到可用端口")


class Handler(SimpleHTTPRequestHandler):
    def log_message(self, fmt: str, *args) -> None:
        print("[%s] %s" % (self.log_date_time_string(), fmt % args))

    def _guard(self) -> bool:
        if self.headers.get("X-Gaigao") != "1":
            self._json(403, {"ok": False, "error": "请求来源不对"})
            return False
        return True

    def _json(self, code: int, payload: dict) -> None:
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def _send_bytes(self, data: bytes, content_type: str) -> None:
        self.send_response(200)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(data)

    def _read_json(self) -> dict:
        length = int(self.headers.get("Content-Length", "0"))
        if length > MAX_UPLOAD:
            raise ValueError("内容太大")
        raw = self.rfile.read(length)
        return json.loads(raw.decode("utf-8"))

    def do_GET(self) -> None:
        parsed = urllib.parse.urlparse(self.path)
        path = urllib.parse.unquote(parsed.path)
        if path in ("/", "/index.html"):
            return self._send_file(os.path.join(WEB_DIR, "index.html"), "text/html; charset=utf-8")
        if path in ("/app.css", "/app.js"):
            name = path.lstrip("/")
            ctype = "text/css; charset=utf-8" if name.endswith(".css") else "text/javascript; charset=utf-8"
            return self._send_file(os.path.join(WEB_DIR, name), ctype)
        if path == "/api/list":
            if not self._guard():
                return
            root = current_root()
            return self._json(200, {"ok": True, "root": root, "files": list_html(root)})
        if path == "/api/file":
            if not self._guard():
                return
            qs = urllib.parse.parse_qs(parsed.query)
            rel = (qs.get("path") or [""])[0]
            target = safe_join(current_root(), rel)
            if not target or not os.path.isfile(target):
                return self._json(404, {"ok": False, "error": "找不到这个文件"})
            with open(target, "r", encoding="utf-8", errors="replace") as f:
                raw = f.read()
            texts = [item[2] for item in editable_spans(raw)]
            return self._json(200, {"ok": True, "path": rel, "html": raw, "texts": texts})
        if path.startswith("/raw/"):
            rel = path[len("/raw/") :]
            target = safe_join(current_root(), rel)
            if not target or not os.path.isfile(target):
                self.send_error(404, "Not Found")
                return
            ctype = self.guess_type(target)
            with open(target, "rb") as f:
                data = f.read()
            return self._send_bytes(data, ctype)
        self.send_error(404, "Not Found")

    def do_POST(self) -> None:
        parsed = urllib.parse.urlparse(self.path)
        path = urllib.parse.unquote(parsed.path)
        if not self._guard():
            return
        try:
            if path == "/api/choose-folder":
                chosen = choose_folder()
                if not chosen:
                    return self._json(200, {"ok": False, "cancelled": True})
                root = set_root(chosen)
                return self._json(200, {"ok": True, "root": root, "files": list_html(root)})
            if path == "/api/save":
                payload = self._read_json()
                rel = payload.get("path") or ""
                target = safe_join(current_root(), rel)
                if not target or not os.path.isfile(target):
                    raise ValueError("找不到这个文件")
                ensure_backup(target)
                with open(target, "r", encoding="utf-8", errors="replace") as f:
                    raw = f.read()
                mode = "text"
                if isinstance(payload.get("texts"), list):
                    try:
                        updated = apply_text_edits(raw, [str(x) for x in payload["texts"]])
                    except ValueError:
                        if not isinstance(payload.get("html"), str):
                            raise
                        updated = payload["html"]
                        mode = "page"
                elif isinstance(payload.get("html"), str):
                    updated = payload["html"]
                    mode = "page"
                else:
                    raise ValueError("没有可保存的内容")
                tmp = target + ".tmp"
                with open(tmp, "w", encoding="utf-8", newline="") as f:
                    f.write(updated)
                os.replace(tmp, target)
                return self._json(200, {"ok": True, "mode": mode, "backup": os.path.basename(target) + ".bak"})
            if path == "/api/upload":
                return self._upload()
            self.send_error(404, "Not Found")
        except Exception as exc:
            self._json(400, {"ok": False, "error": str(exc)})

    def _upload(self) -> None:
        length = int(self.headers.get("Content-Length", "0"))
        if length <= 0 or length > MAX_UPLOAD:
            raise ValueError("文件太大或是空的")
        ctype = self.headers.get("Content-Type", "")
        if "multipart/form-data" not in ctype:
            raise ValueError("上传格式不对")
        boundary = None
        for part in ctype.split(";"):
            part = part.strip()
            if part.startswith("boundary="):
                boundary = part.split("=", 1)[1].strip().strip('"')
        if not boundary:
            raise ValueError("上传格式不对")
        body = self.rfile.read(length)
        saved = []
        root = current_root()
        os.makedirs(root, exist_ok=True)
        marker = b"--" + boundary.encode("utf-8")
        for chunk in body.split(marker):
            if not chunk or chunk in (b"--", b"--\r\n", b"\r\n"):
                continue
            if chunk.startswith(b"\r\n"):
                chunk = chunk[2:]
            if chunk.endswith(b"\r\n"):
                chunk = chunk[:-2]
            if chunk.endswith(b"--"):
                chunk = chunk[:-2]
            header_blob, _, data = chunk.partition(b"\r\n\r\n")
            if not _:
                continue
            headers = header_blob.decode("utf-8", "replace")
            filename = None
            for line in headers.split("\r\n"):
                if line.lower().startswith("content-disposition:"):
                    for item in line.split(";"):
                        item = item.strip()
                        if item.startswith("filename="):
                            filename = item.split("=", 1)[1].strip().strip('"')
            if not filename:
                continue
            rel = filename.replace("\\", "/").lstrip("/")
            target = safe_join(root, rel)
            if not target:
                continue
            os.makedirs(os.path.dirname(target), exist_ok=True)
            with open(target, "wb") as f:
                f.write(data)
            saved.append(rel)
        if not saved:
            raise ValueError("没有收到文件")
        self._json(200, {"ok": True, "saved": saved, "files": list_html(root)})

    def _send_file(self, path: str, content_type: str) -> None:
        with open(path, "rb") as f:
            data = f.read()
        self._send_bytes(data, content_type)


def self_check() -> None:
    sample = (
        "<!DOCTYPE html>\n<html><head><title>题 &amp; 目</title>"
        "<style>p{color:red}</style></head>"
        "<body><!--注--><p>你好 &amp; 世界</p>\n<p>第二段</p>"
        "<script>var a = '<p>x</p>';</script></body></html>"
    )
    spans = scan_text_nodes(sample)
    decoded = [item[2] for item in spans]
    assert "题 & 目" in decoded, decoded
    assert "你好 & 世界" in decoded, decoded
    assert "第二段" in decoded, decoded
    assert all("<p>x</p>" not in item for item in decoded)
    editable = [item[2] for item in editable_spans(sample)]
    edited = list(editable)
    edited[editable.index("你好 & 世界")] = "你好，世界"
    updated = apply_text_edits(sample, edited)
    assert "你好，世界" in updated
    assert "题 &amp; 目" in updated
    assert "var a = '<p>x</p>';" in updated
    assert "p{color:red}" in updated
    print("self-check ok", len(spans), "text nodes")


def main() -> None:
    if "--check" in sys.argv:
        self_check()
        return
    os.makedirs(DEFAULT_ROOT, exist_ok=True)
    if len(sys.argv) > 1 and not sys.argv[1].startswith("-"):
        set_root(sys.argv[1])
    self_check()
    port = pick_port()
    url = "http://%s:%s/" % (HOST, port)
    server = ThreadingHTTPServer((HOST, port), Handler)
    print("")
    print("改稿台已经打开。")
    print("浏览器地址：%s" % url)
    print("当前文件夹：%s" % current_root())
    print("用完后回到这个窗口，按 Control+C 结束。")
    print("不要关掉这个窗口，否则浏览器里不能保存。")
    print("")
    threading.Timer(0.5, lambda: webbrowser.open(url)).start()
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\n已结束。")
        server.server_close()


if __name__ == "__main__":
    main()
