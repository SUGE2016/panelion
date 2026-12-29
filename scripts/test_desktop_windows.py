"""Smoke-test the extracted NSIS executable with an isolated WebView2 profile."""

import http.server
import json
import os
import socket
import subprocess
import tempfile
import threading
import time
from pathlib import Path
from playwright.sync_api import sync_playwright, expect, Error


class Fixture(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        self.send_response(200)
        self.send_header("Content-Type", "text/html")
        self.end_headers()
        self.wfile.write(b"<title>Panelion fixture</title><p>Ready</p>")

    do_HEAD = do_GET


def main():
    exe = Path(os.environ["TEST_DESKTOP_EXE"]).resolve(strict=True)
    with (
        tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as temp,
        socket.socket() as sock,
        http.server.HTTPServer(("127.0.0.1", 0), Fixture) as web,
    ):
        home = Path(temp)
        config = home / ".kanban" / "desktop-config.json"
        config.parent.mkdir()
        config.write_text('{"openBoard":false}')
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
        sock.close()
        env = dict(
            os.environ,
            HOME=temp,
            WEBVIEW2_USER_DATA_FOLDER=str(home / "WebView"),
            WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS=f"--remote-debugging-port={port}",
        )
        info = subprocess.STARTUPINFO()
        info.dwFlags |= subprocess.STARTF_USESHOWWINDOW
        info.wShowWindow = subprocess.SW_HIDE
        threading.Thread(target=web.serve_forever, daemon=True).start()
        proc = subprocess.Popen([str(exe)], cwd=temp, env=env, startupinfo=info)
        try:
            with sync_playwright() as pw:
                for _ in range(50):
                    assert proc.poll() is None
                    try:
                        browser = pw.chromium.connect_over_cdp(
                            f"http://127.0.0.1:{port}", timeout=1800
                        )
                        break
                    except Error:
                        time.sleep(0.25)
                else:
                    raise AssertionError("WebView2 did not start")
                ctx = browser.contexts[0]
                pg = ctx.pages[0] if ctx.pages else ctx.wait_for_event("page")
                pg.set_default_timeout(10000)
                field = pg.locator("input[placeholder]").first
                url = f"http://127.0.0.1:{web.server_port}/"
                field.fill(url)
                pg.get_by_text("保存配置", exact=True).click()
                pg.get_by_text("配置已保存").wait_for()
                assert json.loads(config.read_text())["homeUrl"] == url
                if os.environ.get("TEST_SCREENSHOT"):
                    pg.screenshot(path=os.environ["TEST_SCREENSHOT"])
                pg.reload()
                expect(field).to_have_value(url)
                print("PASS save and reload")
                field.fill("bad URL")
                pg.get_by_text("打开看板", exact=True).click()
                pg.get_by_text("看板地址无法使用", exact=True).wait_for()
                print("PASS invalid address displays error")
                field.fill(url)
                pg.get_by_text("打开看板", exact=True).click()
                board = next(p for p in ctx.pages if p != pg)
                expect(board).to_have_title("Panelion fixture", timeout=12000)
                print("PASS opening a valid board after correction")
        finally:
            web.shutdown()
            if proc.poll() is None:
                subprocess.run(
                    [
                        "powershell.exe",
                        "-NoProfile",
                        "-Command",
                        f"(Get-Process -Id {proc.pid}).CloseMainWindow()",
                    ],
                    capture_output=True,
                )
                try:
                    proc.wait(4)
                except subprocess.TimeoutExpired:
                    proc.terminate()
                    proc.wait(4)


if __name__ == "__main__":
    main()
