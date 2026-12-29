"""Smoke-test the extracted NSIS executable with an isolated WebView2 profile."""

import ctypes
from ctypes import wintypes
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


def window_for(pid, title):
    user = ctypes.windll.user32
    found = []

    @ctypes.WINFUNCTYPE(wintypes.BOOL, wintypes.HWND, wintypes.LPARAM)
    def visit(hwnd, _):
        owner = wintypes.DWORD()
        user.GetWindowThreadProcessId(hwnd, ctypes.byref(owner))
        if owner.value == pid:
            name = ctypes.create_unicode_buffer(256)
            user.GetWindowTextW(hwnd, name, 256)
            if name.value == title:
                found.append(hwnd)
        return True

    for _ in range(100):
        user.EnumWindows(visit, 0)
        if found:
            break
        time.sleep(0.1)
    assert len(found) == 1, (title, found)
    return found[0]


def wait_visible(hwnd, expected):
    user = ctypes.windll.user32
    for _ in range(100):
        if user.IsWindow(hwnd) and bool(user.IsWindowVisible(hwnd)) == expected:
            if not expected or not user.IsIconic(hwnd):
                return
        time.sleep(0.05)
    raise AssertionError(f"Expected window visibility: {expected}")


def board_views(ctx, settings, url):
    for _ in range(100):
        pages = [p for p in ctx.pages if p != settings]
        board = next((p for p in pages if p.url.startswith(url)), None)
        chrome = next((p for p in pages if p.title() == "Panelion · 工位标题栏"), None)
        if board and chrome:
            return board, chrome
        settings.wait_for_timeout(100)
    raise AssertionError("Missing board or title bar")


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
        threading.Thread(target=web.serve_forever, daemon=True).start()
        proc = subprocess.Popen([str(exe)], cwd=temp, env=env)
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
                field.wait_for()
                settings = window_for(proc.pid, "柔性看板工位端")
                wait_visible(settings, True)
                assert not pg.locator("input[type=checkbox]").is_checked()
                print("PASS manual startup shows station settings")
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
                board, chrome = board_views(ctx, pg, url)
                expect(board).to_have_title("Panelion fixture", timeout=12000)
                print("PASS opening a valid board after correction")
                hwnd = window_for(proc.pid, "柔性看板")
                wait_visible(hwnd, True)
                user = ctypes.windll.user32
                assert not user.GetMenu(hwnd)
                # Tao keeps WS_CAPTION for Windows snapping even when it draws no title.
                outer = wintypes.RECT()
                origin = wintypes.POINT()
                assert user.GetWindowRect(hwnd, ctypes.byref(outer))
                assert user.ClientToScreen(hwnd, ctypes.byref(origin))
                assert origin.y - outer.top < 20
                assert abs(chrome.evaluate("innerHeight") - 40) <= 1
                expect(chrome.get_by_role("button")).to_have_count(6)
                board.evaluate("window.keepState = 42")
                for _ in range(2):
                    assert user.PostMessageW(settings, 0x10, 0, 0)  # WM_CLOSE
                    wait_visible(settings, False)
                    chrome.get_by_role("button", name="工位配置").click()
                    wait_visible(settings, True)
                    expect(field).to_have_value(url)
                    expect(board).to_have_title("Panelion fixture")
                    assert board.evaluate("window.keepState") == 42
                print("PASS title bar opens the same settings and preserves the board")
                assert user.PostMessageW(settings, 0x10, 0, 0)
                wait_visible(settings, False)

                height = board.evaluate("innerHeight")
                chrome.get_by_role("button", name="全屏").click()
                board.wait_for_function(
                    "h => window.__boardFullscreen && innerHeight > h", arg=height
                )
                board.keyboard.press("Escape")
                board.wait_for_function(
                    "h => !window.__boardFullscreen && innerHeight === h", arg=height
                )
                assert board.evaluate("window.keepState") == 42
                print("PASS fullscreen and Escape restore the board layout")

                chrome.get_by_role("button", name="还原").click()
                expect(chrome.get_by_role("button", name="最大化")).to_be_visible()
                assert not user.IsZoomed(hwnd)
                chrome.get_by_role("button", name="最大化").click()
                expect(chrome.get_by_role("button", name="还原")).to_be_visible()
                assert user.IsZoomed(hwnd)
                chrome.get_by_role("button", name="最小化").click()
                for _ in range(100):
                    if user.IsIconic(hwnd):
                        break
                    time.sleep(0.05)
                assert user.IsIconic(hwnd)
                user.ShowWindow(hwnd, 9)  # SW_RESTORE
                wait_visible(hwnd, True)
                assert board.evaluate("window.keepState") == 42
                print("PASS restore, maximize and minimize without losing state")

                with board.expect_event("load", timeout=10000):
                    chrome.get_by_role("button", name="刷新").click()
                expect(board).to_have_title("Panelion fixture")
                assert board.evaluate("window.keepState") is None
                print("PASS title bar refresh reloads only the board")
                chrome.get_by_role("button", name="关闭").click(no_wait_after=True)
                assert proc.wait(10) == 0

            # No board exists on manual restart, so closing settings must exit.
            assert not json.loads(config.read_text())["openBoard"]
            proc = subprocess.Popen([str(exe)], cwd=temp, env=env)
            settings = window_for(proc.pid, "柔性看板工位端")
            wait_visible(settings, True)
            assert user.PostMessageW(settings, 0x10, 0, 0)
            assert proc.wait(10) == 0
            print("PASS manual restart and exit without a board")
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
