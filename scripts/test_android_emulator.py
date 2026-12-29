"""Exercise the debug APK on a fresh, disposable Android emulator."""

import os
import subprocess
import time
import re
import xml.etree.ElementTree as ET
from pathlib import Path
import shlex


def main():
    serial = os.environ["ANDROID_SERIAL"]
    assert re.fullmatch(r"emulator-\d+", serial)
    prefix = shlex.split(os.environ.get("TEST_ADB", "adb")) + ["-s", serial]

    def adb(*args):
        return subprocess.check_output(prefix + list(args), timeout=35)

    def shell(*args):
        return adb("shell", *args).decode()

    def view():
        shell("uiautomator", "dump", "/sdcard/panelion.xml")
        return ET.fromstring(adb("exec-out", "cat", "/sdcard/panelion.xml"))

    def tap(name):
        nodes = view()
        for node in nodes.iter("node"):
            if node.get("resource-id", "").endswith("/" + name):
                x, y, r, b = map(int, re.findall(r"\d+", node.get("bounds")))
                shell("input", "tap", str((x + r) // 2), str((y + b) // 2))
                time.sleep(1)
                return
        raise AssertionError(name)

    def restart():
        shell("am", "force-stop", "com.cloume.maps")
        assert "Status: ok" in shell("am", "start", "-W", "-n", "com.cloume.maps/.MainActivity")
        time.sleep(4)

    url = "http://127.0.0.1:18899/"
    server = """while read -r line; do [ "${#line}" -le 1 ] && break; done
printf 'HTTP/1.1 200 OK\\r\\nContent-Type: text/html; charset=utf-8\\r\\nConnection: close\\r\\n\\r\\n<meta name=viewport content=width=device-width><title>Panelion</title><h1>Panelion</h1><p>Android 14 test board</p>'"""
    script = "/data/local/tmp/panelion-http.sh"
    shell("printf %s " + shlex.quote(server) + " > " + script)
    server_process = subprocess.Popen(
        prefix + ["shell", "echo $$; exec toybox nc -s 127.0.0.1 -p 18899 -L sh " + script],
        stdin=subprocess.DEVNULL,
        stdout=subprocess.PIPE,
    )
    pid = int(server_process.stdout.readline())
    try:
        restart()
        tap("btn_retry")
        time.sleep(3)
        tap("btn_setting")
        tap("verify_button")
        tap("web_url")
        shell("input", "text", url)
        shell("input", "keyevent", "4")
        time.sleep(1)
        tap("confirm_button")
        print("PASS retry, settings and save")
        for _ in range(2):
            restart()
            for _ in range(6):
                if any(
                    "Android 14 test board" in node.get("text", "") for node in view().iter("node")
                ):
                    break
                time.sleep(1)
            else:
                raise AssertionError("Saved board not visible")
            print("PASS cold launch at saved address")
        if os.environ.get("TEST_SCREENSHOT"):
            Path(os.environ["TEST_SCREENSHOT"]).write_bytes(adb("exec-out", "screencap", "-p"))
    finally:
        shell(f"if grep -q '{script}' /proc/{pid}/cmdline; then kill -TERM {pid}; fi")
        server_process.terminate()
        server_process.wait(timeout=10)
        shell("rm", "-f", script)


if __name__ == "__main__":
    main()
