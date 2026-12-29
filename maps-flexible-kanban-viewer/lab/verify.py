"""Browser acceptance: real login, published dashboard, interaction and reload."""

import hashlib
import importlib.util
import json
import os
from pathlib import Path
import re
import sys
import tempfile
from unittest.mock import patch
from urllib.parse import urlsplit

from playwright.sync_api import expect, sync_playwright
from library_checks import CHART, GRAPH, verify_libraries

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "scripts"))
from service_fixture import ROOT, ServiceFixture  # noqa: E402
from test_demo_browser import check_shell_embeds  # noqa: E402


def publish(demo, token):
    folder = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "legacy"
    rows = json.loads((folder / "manifest.json").read_text(encoding="utf-8"))["widgets"]
    assert len(rows) == 11
    client = demo.KanbanClient(demo.BASE, token)
    app = client.create_app(
        "Runtime fixtures", app_type=demo.APP_TYPE, comment="Sandbox"
    )
    layout = client.create_page(app["id"], "Legacy", title="Legacy")
    group = client.request("POST", "/widgetGroups", body={"name": "Runtime fixtures"})
    tags = []
    with (
        tempfile.TemporaryDirectory() as tmp,
        patch.object(demo, "__file__", str(Path(tmp) / "create_demo.py")),
    ):

        def place(row, data, target):
            (Path(tmp) / "dashboard.js").write_bytes(data)
            src = demo.upload_script(client)
            item = client.request(
                "POST",
                "/widgets/create",
                body={
                    "name": row["name"],
                    "widgetName": Path(row["file"]).stem,
                    "groupId": group["id"],
                    "groupName": "Runtime fixtures",
                    "src": src,
                    "propertiesString": "{}",
                    "metaString": json.dumps(dict(row, format="custom-element")),
                },
            )
            client.place(target, item["id"])

        for row in rows:
            data = (folder / row["file"]).read_bytes()
            assert hashlib.sha256(data).hexdigest() == row["sha256"]
            place(row, data, layout["id"])
            tags.append(row["tag"])
        pages = {}
        for name, script in (("chart", CHART), ("graph", GRAPH)):
            pages[name] = client.create_page(app["id"], name, title=name)["id"]
            row = {
                "name": name,
                "file": name + ".js",
                "runtime": "vue2",
                "tag": "probe-" + name,
            }
            place(row, script.encode(), pages[name])
    client.publish(app["id"])
    client.request(
        "PUT",
        "/app",
        query={"appId": app["id"]},
        body={**app, "homeUrl": layout["id"], "isRelease": True},
    )
    print("PASS published", len(tags), "original scripts; SHA-256 verified")
    return layout["id"], tags, pages, {row["runtime"] for row in rows}


def main():
    native = "--native" in sys.argv
    with ServiceFixture(
        {"KANBAN_SHELL_EMBED_ORIGINS": "https://reports.example"}
    ) as service:
        spec = importlib.util.spec_from_file_location(
            "demo", ROOT / "examples/create_demo.py"
        )
        demo = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(demo)
        demo.BASE = service.base
        token = service.login()["access_token"]
        published = demo.create(token)
        page_id, tags, pages, runtimes = publish(demo, token)
        downloads = 0 if native else 1  # The existing demo dashboard uses Vue 2.
        dist = Path(
            os.environ.get(
                "KANBAN_VIEWER_DIST",
                Path(__file__).parent.parent / "dist",
            )
        )
        if not (dist / "index.html").is_file():
            raise FileNotFoundError("Build Viewer before running the browser test")

        origin = service.base.rsplit("/", 1)[0]
        dist = dist.resolve()

        def serve(route):
            if route.request.url.startswith(service.base + "/"):
                return route.continue_()
            path = urlsplit(route.request.url).path.lstrip("/") or "index.html"
            asset = (dist / path).resolve()
            if asset.is_relative_to(dist) and asset.is_file():
                return route.fulfill(path=asset)
            return route.abort()

        with sync_playwright() as playwright:
            browser = playwright.chromium.launch()
            try:
                page = browser.new_page(viewport={"width": 1440, "height": 1000})
                errors = []
                messages = []
                page.on(
                    "request",
                    lambda req: messages.append(req.url)
                    if "/api/message/" in req.url
                    else None,
                )
                page.on("pageerror", lambda error: errors.append(str(error)))
                libraries = []

                def record_library(req):
                    match = re.search(r"/js/widget-(echarts|x6)\.", req.url)
                    if match:
                        libraries.append(match[1])

                page.on("request", record_library)
                runtime = []
                page.on(
                    "request",
                    lambda r: runtime.append(r.url)
                    if "/widget-runtime/vue2.js" in r.url
                    else None,
                )

                def on_console(m):
                    if m.type == "error" and not m.text.startswith(
                        "Failed to load resource"
                    ):
                        errors.append(m.text[:220])
                        print("error", m.text[:220])

                page.on("console", on_console)
                page.route(origin + "/**", serve)
                page.goto(origin + "/#/login")
                page.get_by_placeholder("用户名", exact=True).fill("admin")
                assert page.evaluate("!window.X6")
                assert page.evaluate("!!(window.vue && widgetHost.Vue)") == native
                page.get_by_placeholder("密码", exact=True).fill(service.password)
                page.route(
                    "**/auth/login",
                    lambda route: route.fulfill(
                        json={"code": -1, "message": "Test login notice"}
                    ),
                    times=1,
                )
                page.get_by_role("button", name="登录", exact=True).click()
                expect(page.locator(".el-message")).to_contain_text("Test login notice")
                page.get_by_role("button", name="登录", exact=True).click()
                card = page.get_by_text("通用生产看板", exact=True)
                expect(card).to_be_visible(timeout=30000)
                assert page.evaluate("!window.X6 && !window.echarts")
                assert page.evaluate("!!(window.vue || widgetHost.Vue)") == native
                assert not runtime
                print(
                    "PASS login and Apps",
                    "built-in Vue 2" if native else "without Vue 2",
                )
                assert not messages, messages
                base = page.url.split("#")[0]
                if runtimes == {"vue3"} and not native:
                    page.goto(base + "#/app/" + page_id)
                    page.wait_for_function(
                        "Array.from(document.querySelectorAll('.widget-ce-slot > *')).filter(el=>el._instance).length===11"
                    )
                    assert not runtime and page.evaluate("!widgetHost.Vue")
                    page.goto(base + "#/apps")
                    expect(card).to_be_visible()
                    print(
                        "PASS 11 modern widgets without Vue 2 before opening legacy dashboard"
                    )
                link = base + "#/app/" + published["page_id"]
                dashboard = page.locator("hqit-demo-dashboard")
                page.goto(link)
                expect(dashboard).to_be_visible(timeout=15000)
                selected = "JSON.parse(localStorage.selectAppInfo).id"
                assert page.evaluate(selected) == published["app_id"]
                page.goto(base + "#/app/missing-page")
                unavailable = re.compile(
                    "页面不存在或无权访问|Page not found or access denied"
                )
                expect(page.locator("#appBody [role=alert]")).to_have_text(unavailable)
                expect(dashboard).to_have_count(0)
                page.route(
                    "**/pages/denied-page*",
                    lambda route: route.fulfill(status=403, json={}),
                )
                with page.expect_response(
                    lambda response: response.status == 403
                    and "/pages/denied-page" in response.url
                ):
                    page.goto(base + "#/app/denied-page")
                expect(page.locator("#appBody [role=alert]")).to_have_text(unavailable)
                page.evaluate(
                    "localStorage.selectAppInfo = JSON.stringify({id:'previous-app'})"
                )
                page.goto(link)
                expect(dashboard).to_be_visible(timeout=15000)
                assert page.evaluate(selected) == published["app_id"]
                assert not messages, messages
                page.goto(base + "#/apps")
                card.click(timeout=30000)
                expect(dashboard.locator(".eyebrow")).to_have_text(
                    "Panelion", timeout=30000
                )
                expect(
                    dashboard.get_by_role("heading", name="生产运营总览")
                ).to_be_visible(timeout=30000)
                expect(dashboard.locator("[data-completed]")).to_have_text("946")
                dashboard.get_by_role("button", name="模拟下一批").click()
                expect(dashboard.locator("[data-completed]")).to_have_text("958")
                expect(dashboard.get_by_role("status")).to_have_text("已模拟 1 批")
                print(
                    "PASS deep link, missing and denied pages, app re-entry, dashboard interaction"
                )
                assert len(runtime) == downloads, runtime
                page.goto(base + "#/app/" + page_id)
                page.wait_for_function(
                    """tags=>tags.every(tag=>Array.from(document.querySelectorAll(".widget-ce-slot > *")).some(el=>el.localName.startsWith(tag) && (el._vm || el._instance) && el.firstElementChild))""",
                    arg=tags,
                    timeout=12000,
                )
                assert page.locator(".widget-ce-slot > *").count() == 11
                for cls in ("el-switch", "el-date-editor", "el-table", "el-card"):
                    expect(page.locator(".widget-ce-slot ." + cls)).to_have_count(1)
                if runtimes == {"vue2"}:
                    # The standalone runtime supplies the original Element UI themes.
                    for selector, prop, value in (
                        (".el-switch", "display", "flex"),
                        (".el-table", "position", "relative"),
                        (".el-card", "overflow", "hidden"),
                        (".el-date-editor", "position", "relative"),
                    ):
                        expect(page.locator(".widget-ce-slot " + selector)).to_have_css(prop, value)
                assert page.evaluate("widgetHost.Vue.version.startsWith('2.')")
                assert page.evaluate(
                    "!window.X6 && !window.echarts && !widgetHost.Vue.prototype.$echarts"
                )
                assert page.evaluate(
                    "typeof widgetHost.Vue.prototype.$EventBus?.$emit==='function'"
                )
                assert len(runtime) == downloads, runtime
                page.evaluate(
                    "window.oldNodes=Array.from(document.querySelectorAll('.widget-ce-slot > *'))"
                )
                page.goto(base + "#/apps")
                expect(card).to_be_visible()
                page.wait_for_function(
                    "oldNodes.every(el=>!el.isConnected && !el._vm && !el._instance)"
                )
                page.goto(base + "#/app/" + page_id)
                page.wait_for_function(
                    "Array.from(document.querySelectorAll('.widget-ce-slot > *')).filter(el=>el._vm || el._instance).length===11"
                )
                assert len(runtime) == downloads
                print(
                    f"PASS 11 {sorted(runtimes)} widgets and controls, {downloads} Vue 2 requests, teardown and remount"
                )
                expect(page.locator(".el-message")).to_have_count(0, timeout=7000)
                assert not errors, errors[:3]
                verify_libraries(page, base, pages, libraries, native)
                assert not errors, errors[:3]
                check_shell_embeds(page, service)
                assert not errors, errors[:3]
                page.goto(base + "#/settings")
                page.locator(".add-btn").click()
                page.locator(".drawer-more__toggle").click()
                controls = page.locator(".drawer-more__body select")
                expect(controls).to_have_count(2)
                controls.nth(0).select_option("no-referrer")
                controls.nth(1).select_option("lazy")
                expect(controls.nth(0)).to_have_value("no-referrer")
                expect(controls.nth(1)).to_have_value("lazy")
                assert not errors, errors[:3]
                print("PASS settings, embed navigation and selectors")
            finally:
                browser.close()


if __name__ == "__main__":
    main()
