"""Linux GTK/WebKit smoke test using real Tauri IPC and isolated application data."""

import argparse
import base64
import http.server
import json
import os
from pathlib import Path
import signal
import socket
import subprocess
import tempfile
import threading
import time
import urllib.error
import urllib.request


def free_port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


def wait_for(check, timeout=30):
    deadline = time.monotonic() + timeout
    last = None
    while time.monotonic() < deadline:
        try:
            result = check()
            if result:
                return result
        except (OSError, RuntimeError) as error:
            last = error
        time.sleep(0.2)
    raise TimeoutError(f"Condition timed out: {last}")


class WebDriver:
    def __init__(self, port):
        self.base = f"http://127.0.0.1:{port}"
        self.session = None

    def request(self, method, path, data=None):
        req = urllib.request.Request(
            self.base + path,
            data=None if data is None else json.dumps(data).encode(),
            headers={"Content-Type": "application/json"},
            method=method,
        )
        try:
            with urllib.request.urlopen(req, timeout=45) as response:
                result = json.load(response)
        except urllib.error.HTTPError as error:
            raise RuntimeError(error.read().decode()) from error
        value = result.get("value")
        if isinstance(value, dict) and "error" in value:
            raise RuntimeError(str(value))
        return value

    def call(self, method, path, data=None):
        return self.request(method, f"/session/{self.session}" + path, data)

    def start(self, binary):
        value = self.request(
            "POST",
            "/session",
            {
                "capabilities": {
                    "alwaysMatch": {
                        "browserName": "wry",
                        "tauri:options": {"application": str(binary)},
                    }
                }
            },
        )
        self.session = value["sessionId"]
        self.call("POST", "/timeouts", {"script": 10000, "pageLoad": 30000, "implicit": 0})

    def stop(self):
        if self.session:
            self.call("DELETE", "")
            self.session = None

    def js(self, script, *args):
        return self.call("POST", "/execute/sync", {"script": script, "args": list(args)})

    def window(self, predicate):
        for handle in self.call("GET", "/window/handles"):
            self.call("POST", "/window", {"handle": handle})
            if predicate(self.js("return location.href")):
                return handle
        return None

    def element(self, selector):
        value = self.call("POST", "/element", {"using": "css selector", "value": selector})
        return value["element-6066-11e4-a52e-4f735466cecf"]

    def click(self, selector):
        self.call("POST", "/element/" + self.element(selector) + "/click", {})

    def fill(self, selector, text):
        element = self.element(selector)
        self.call("POST", f"/element/{element}/clear", {})
        self.call("POST", f"/element/{element}/value", {"text": text})

    def screenshot(self, path):
        path.write_bytes(base64.b64decode(self.call("GET", "/screenshot")))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--binary", type=Path, required=True)
    parser.add_argument("--driver", type=Path, required=True)
    parser.add_argument("--artifacts", type=Path, required=True)
    parser.add_argument("--backend", choices=("x11", "wayland"), default="x11")
    args = parser.parse_args()
    args.artifacts.mkdir(parents=True, exist_ok=True)
    checks = []

    class Handler(http.server.BaseHTTPRequestHandler):
        def do_GET(self):
            if self.path != "/board":
                self.send_response(404)
                self.end_headers()
                return
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.end_headers()
            self.wfile.write(b"""<!doctype html><html><head><title>Native fixture</title></head>
                <body><h1 id="app">Native board</h1>
                <a id="settings" href="https://desktop.kanban.local/settings">Settings</a>
                <script>localStorage.setItem('selectAppInfo',JSON.stringify({id:'demo',name:'Native Demo'}));
                localStorage.setItem('kanban.pageId','page-1');</script></body></html>""")

        def log_message(self, *_args):
            pass

    server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    board_url = f"http://127.0.0.1:{server.server_port}/board"
    port, native_port = free_port(), free_port()
    driver = WebDriver(port)
    with tempfile.TemporaryDirectory(prefix="panelion-native-profile-") as profile:
        profile = Path(profile)
        config = profile / ".kanban/desktop-config.json"
        config.parent.mkdir()
        config.write_text(json.dumps({"homeUrl": board_url, "openBoard": True}))
        env = os.environ.copy()
        env.update(
            HOME=str(profile),
            XDG_CONFIG_HOME=str(profile / "config"),
            XDG_DATA_HOME=str(profile / "data"),
            XDG_CACHE_HOME=str(profile / "cache"),
            GDK_BACKEND=args.backend,
            WEBKIT_DISABLE_COMPOSITING_MODE="1",
        )
        with (args.artifacts / "native-driver.log").open("w") as log:
            process = subprocess.Popen(
                [str(args.driver), "--port", str(port), "--native-port", str(native_port)],
                env=env,
                stdout=log,
                stderr=log,
                start_new_session=True,
            )
            try:
                wait_for(lambda: driver.request("GET", "/status"))
                driver.start(args.binary)
                wait_for(lambda: driver.window(lambda url: url == board_url))
                assert (
                    driver.js("return document.querySelector('#app').textContent") == "Native board"
                )
                checks.append("native remote board loaded")
                driver.screenshot(args.artifacts / "native-board.png")
                driver.click("#settings")

                def settings_url(url):
                    return url.startswith(("tauri://", "http://tauri.localhost"))

                wait_for(lambda: driver.window(settings_url))
                wait_for(
                    lambda: driver.js("return document.querySelector('input')?.value") == board_url
                )
                assert driver.js("return document.title") == "工位设置 · Panelion"
                checks.append("settings loaded configuration through real IPC")
                for _ in range(3):
                    wait_for(lambda: driver.window(lambda url: url == board_url))
                    driver.click("#settings")
                    wait_for(lambda: driver.window(settings_url))
                    assert driver.js("return document.querySelector('input').value") == board_url
                checks.append("repeated settings activation retained configuration")
                driver.click("button.block")
                wait_for(
                    lambda: driver.js(
                        "return document.querySelector('.current')?.textContent.includes('Native Demo')"
                    )
                )
                saved = json.loads(config.read_text())
                assert (saved["appId"], saved["pageId"]) == ("demo", "page-1")
                checks.append("remember current board persisted through native bridge")
                driver.click(".row button.ghost")
                wait_for(
                    lambda: driver.js(
                        "return document.querySelector('.notice strong')?.textContent"
                    )
                    == "配置已保存"
                )
                checks.append("save configuration IPC succeeded")
                driver.screenshot(args.artifacts / "native-settings.png")
                # Browser-engine CSP test inside the real native settings WebView.
                driver.js(
                    "window.injected=false;var s=document.createElement('script');s.textContent='window.injected=true';document.body.append(s)"
                )
                assert driver.js("return window.injected") is False
                checks.append("native settings CSP blocked injected inline script")
                driver.stop()
                driver.start(args.binary)
                wait_for(lambda: driver.window(lambda url: url == board_url))
                preset = driver.js("return window._config.flexSpecificApp")
                assert (
                    preset["selectAppInfo"]["id"] == "demo" and preset["selectPageId"] == "page-1"
                )
                checks.append("restart restored selected app and page")
                driver.click("#settings")
                wait_for(lambda: driver.window(settings_url))
                driver.fill("input", board_url.replace("/board", "/missing"))
                driver.click(".row button:not(.ghost)")
                wait_for(lambda: driver.window(lambda url: url.startswith("data:")))
                wait_for(
                    lambda: driver.js("return document.querySelector('#code')?.textContent")
                    == "404"
                )
                assert (
                    driver.js("return document.querySelector('#title').textContent")
                    == "没有找到这个页面"
                )
                checks.append("missing board rendered native status page under hashed CSP")
                driver.screenshot(args.artifacts / "native-status.png")
                driver.click("a.ghost")
                wait_for(lambda: driver.window(settings_url))
                checks.append("status page returned to settings through native navigation")
                driver.stop()
                log.flush()
                native_log = (args.artifacts / "native-driver.log").read_text()
                for failure in (
                    "Gtk-WARNING",
                    "Gtk-CRITICAL",
                    "GTK may only be used",
                    "panicked at",
                ):
                    assert failure not in native_log, native_log
                checks.append("startup and repeated navigation emitted no GTK warnings or panics")
            finally:
                try:
                    driver.stop()
                finally:
                    if process.poll() is None:
                        os.killpg(process.pid, signal.SIGTERM)
                        process.wait(timeout=10)
                    server.shutdown()
                    server.server_close()
                    thread.join()
                    (args.artifacts / "native-checks.json").write_text(json.dumps(checks, indent=2))
    print(json.dumps({"passed": len(checks), "checks": checks}, ensure_ascii=False))


if __name__ == "__main__":
    main()
