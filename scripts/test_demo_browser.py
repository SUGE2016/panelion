"""Browser acceptance: real login, published dashboard, interaction and reload."""

import functools
import http.client
import http.server
import importlib.util
import os
import re
from pathlib import Path
import threading

from playwright.sync_api import expect, sync_playwright
from service_fixture import ROOT, ServiceFixture


def check_shell_embeds(page, service):
    page.set_viewport_size({"width": 1440, "height": 1000})
    page.route(
        "https://reports.example/**",
        lambda route: route.fulfill(content_type="text/html", body="<p>Report ready</p>"),
    )
    page.evaluate("""localStorage.setItem('kanban.shellEmbeds', JSON.stringify([
        {id:'local', name:'Local report', embed:{src:'https://reports.example/view'}}
    ]))""")
    page.goto(page.url.split("#")[0] + "#/settings")
    page.locator(".row").filter(has_text="Local report").get_by_role("button").click(timeout=15000)
    page.locator(".drawer-stack .confirm").click()
    expect(page.locator(".embed-row .label")).to_have_text("Local report")
    token = service.login()["access_token"]
    path = "/settings/shell-embeds"
    item = service.call(path, token=token)[1]["result"][0]
    assert item["id"] != "local"
    page.goto(page.url.split("#")[0] + "#/frame/" + item["id"])
    frame = page.frame_locator('iframe[title="Local report"]')
    expect(frame.get_by_text("Report ready")).to_be_visible()
    frame.locator("p").evaluate("element => element.textContent = 'Batch 958'")
    base = page.url.split("#")[0]
    page.goto(base + "#/apps")
    expect(page.locator('iframe[title="Local report"]')).to_be_hidden()
    page.goto(base + "#/frame/" + item["id"])
    expect(frame.get_by_text("Batch 958")).to_be_visible()
    page.reload()
    expect(frame.get_by_text("Report ready")).to_be_visible()
    service.call(path + "/" + item["id"], "DELETE", token=token)
    page.reload()
    expect(page).to_have_url(page.url.split("#")[0] + "#/apps")
    expect(page.locator('iframe[title="Local report"]')).to_have_count(0)


def check_dashboard_size(page, dashboard):
    initial = page.viewport_size
    for width, height in [(2560, 1440), (820, 600), (initial["width"], initial["height"])]:
        page.set_viewport_size({"width": width, "height": height})
        page.wait_for_function("""() => {
            const stage = document.querySelector(".stage");
            const board = document.querySelector("hqit-demo-dashboard");
            return Math.abs(board.getBoundingClientRect().bottom - stage.getBoundingClientRect().bottom) <= 1;
        }""")
        assert dashboard.evaluate("el => el.scrollWidth <= el.clientWidth + 1")
        if width == 2560:
            assert dashboard.evaluate("el => el.scrollHeight <= el.clientHeight + 1")
            expect(dashboard.get_by_role("status")).to_be_in_viewport()
        if width == 820:
            dashboard.locator("footer").scroll_into_view_if_needed()
            expect(dashboard.get_by_role("status")).to_be_in_viewport()
            dashboard.evaluate("el => el.scrollTop = 0")


def main():
    with ServiceFixture({"KANBAN_SHELL_EMBED_ORIGINS": "https://reports.example"}) as service:
        spec = importlib.util.spec_from_file_location("demo", ROOT / "examples/create_demo.py")
        demo = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(demo)
        demo.BASE = service.base
        published = demo.create(service.login()["access_token"])
        dist = Path(os.environ.get("KANBAN_VIEWER_DIST", ROOT / "maps-flexible-kanban-viewer/dist"))
        if not (dist / "index.html").is_file():
            raise FileNotFoundError("Build Viewer before running the browser test")

        class Handler(http.server.SimpleHTTPRequestHandler):
            def log_message(self, *_args):
                pass

            def proxy(self):
                connection = http.client.HTTPConnection("127.0.0.1", service.port, timeout=20)
                try:
                    body = self.rfile.read(int(self.headers.get("Content-Length", 0)))
                    headers = {
                        k: v
                        for k, v in self.headers.items()
                        if k.lower() not in {"host", "connection"}
                    }
                    connection.request(self.command, self.path, body=body or None, headers=headers)
                    response = connection.getresponse()
                    self.send_response(response.status)
                    for key, value in response.getheaders():
                        if key.lower() not in {"transfer-encoding", "connection"}:
                            self.send_header(key, value)
                    self.end_headers()
                    self.wfile.write(response.read())
                except (BrokenPipeError, TimeoutError, http.client.IncompleteRead):
                    pass
                finally:
                    connection.close()

            def do_GET(self):
                if self.path.startswith("/flexible-kanban/"):
                    self.proxy()
                else:
                    super().do_GET()

            do_POST = proxy
            do_PUT = proxy
            do_DELETE = proxy

        server = http.server.ThreadingHTTPServer(
            ("127.0.0.1", 0), functools.partial(Handler, directory=str(dist))
        )
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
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
                    page.goto(f"http://127.0.0.1:{server.server_port}/#/login")
                    page.get_by_placeholder("用户名", exact=True).fill("admin")
                    assert page.evaluate(
                        "!window.X6 && !window.echarts && !window.vue && !widgetHost.Vue"
                    )
                    page.get_by_placeholder("密码", exact=True).fill(service.password)
                    page.get_by_role("button", name="登录", exact=True).click()
                    card = page.get_by_text("通用生产看板", exact=True)
                    expect(card).to_be_visible(timeout=30000)
                    previews = """performance.getEntriesByType('resource').filter(
                        r => r.name.includes('/editor-preview.') && r.name.endsWith('.js')
                    ).length"""
                    assert page.evaluate(previews) == 0
                    for _ in range(2):
                        page.evaluate(
                            "postMessage({type:'kanban:preview', layout:{id:'test', children:[]}}, location.origin)"
                        )
                        expect(page.locator(".epf__page .heigh")).to_be_attached()
                        page.evaluate(
                            "postMessage({type:'kanban:preview', action:'close'}, location.origin)"
                        )
                        expect(page.locator(".epf")).to_have_count(0)
                    assert page.evaluate(previews) == 1
                    assert page.evaluate(
                        "!window.X6 && !window.echarts && !window.vue && !widgetHost.Vue"
                    )
                    assert not messages, messages
                    base = page.url.split("#")[0]
                    link = base + "#/app/" + published["page_id"]
                    dashboard = page.locator("hqit-demo-dashboard")
                    page.goto(link)
                    expect(dashboard).to_be_visible(timeout=15000)
                    assert page.evaluate(
                        "!window.X6 && !window.echarts && window.vue === widgetHost.Vue && !window.vue.prototype.$echarts"
                    )
                    assert page.evaluate(
                        "window.vue.version.startsWith('2.7.') && typeof window.vue.compile === 'undefined'"
                    )
                    selected = "JSON.parse(localStorage.selectAppInfo).id"
                    assert page.evaluate(selected) == published["app_id"]
                    page.goto(base + "#/app/missing-page")
                    unavailable = re.compile("页面不存在或无权访问|Page not found or access denied")
                    expect(page.locator("#appBody [role=alert]")).to_have_text(unavailable)
                    expect(dashboard).to_have_count(0)
                    page.route(
                        "**/pages/denied-page*", lambda route: route.fulfill(status=403, json={})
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
                    expect(dashboard.locator(".eyebrow")).to_have_text("Panelion", timeout=30000)
                    expect(dashboard.get_by_role("heading", name="生产运营总览")).to_be_visible(
                        timeout=30000
                    )
                    expect(dashboard.locator("[data-completed]")).to_have_text("946")
                    dashboard.get_by_role("button", name="模拟下一批").click()
                    expect(dashboard.locator("[data-completed]")).to_have_text("958")
                    expect(dashboard.get_by_role("status")).to_have_text("已模拟 1 批")
                    check_dashboard_size(page, dashboard)
                    screenshot = os.environ.get("KANBAN_SCREENSHOT")
                    if screenshot:
                        page.screenshot(path=screenshot, full_page=True)

                    def configure_messages(route):
                        response = route.fetch()
                        route.fulfill(
                            response=response,
                            body=response.text() + "\n;window._config.baseUrlMessage='/messages';",
                        )

                    page.route("**/config.js?*", configure_messages)
                    page.route(
                        "**/messages/api/message/unread/count",
                        lambda route: route.fulfill(json={"code": 0, "result": 3}),
                    )
                    page.reload()
                    expect(page.locator(".message-dot .el-badge__content").first).to_have_text("3")
                    assert messages and all(
                        url == base + "messages/api/message/unread/count" for url in messages
                    )
                    expect(dashboard.locator("[data-completed]")).to_have_text("946", timeout=30000)
                    page.set_viewport_size({"width": 768, "height": 1000})
                    expect(dashboard.get_by_role("heading", name="生产运营总览")).to_be_visible()
                    check_shell_embeds(page, service)
                    assert not errors, errors
                    print(
                        "PASS: Viewer login, published dashboard, batch action, reload, tablet viewport, menu import and removal; no JavaScript errors"
                    )
                    manager_dist = ROOT / "maps-flexible-kanban-manager/dist"
                    if not (manager_dist / "index.html").is_file():
                        raise FileNotFoundError("Build Manager before running the browser test")
                    server.RequestHandlerClass = functools.partial(
                        Handler, directory=str(manager_dist)
                    )
                    manager = browser.new_page(viewport={"width": 1440, "height": 1000})
                    manager.on("pageerror", lambda error: errors.append(str(error)))
                    manager.goto(f"http://127.0.0.1:{server.server_port}/#/login")
                    manager.get_by_placeholder("请输入用户名", exact=True).fill("admin")
                    manager.get_by_placeholder("请输入密码", exact=True).fill(service.password)
                    manager.get_by_role("button", name="登录", exact=True).click()
                    expect(manager.get_by_text("生产运营总览", exact=True)).to_be_visible(
                        timeout=30000
                    )
                    with manager.expect_download() as downloaded:
                        manager.get_by_role("button", name="下载", exact=True).click()
                    assert (
                        Path(downloaded.value.path()).read_bytes()
                        == (ROOT / "examples/dashboard.js").read_bytes()
                    )
                    search = manager.get_by_placeholder("请输入元件名称", exact=True)
                    search.fill("no-such-widget")
                    expect(manager.get_by_text("生产运营总览", exact=True)).to_have_count(0)
                    search.fill("")
                    expect(manager.get_by_text("生产运营总览", exact=True)).to_be_visible(
                        timeout=30000
                    )
                    assert not errors, errors
                    print(
                        "PASS: Manager login, widget list, exact downloaded bytes, filter and reset; no JavaScript errors"
                    )
                finally:
                    browser.close()
        finally:
            server.shutdown()
            server.server_close()
            thread.join(timeout=5)


if __name__ == "__main__":
    main()
