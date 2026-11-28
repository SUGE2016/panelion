"""Install and publish the generic dashboard using the existing Kanban API client."""

import getpass
import json
import os
from pathlib import Path
import secrets
import sys
import urllib.parse
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "hqit-kanban-cli"))
from kanban_cli.client import KanbanClient, KanbanError  # noqa: E402

BASE = os.environ.get("KANBAN_URL", "http://127.0.0.1:8010/flexible-kanban").rstrip("/")
APP_TYPE = "hqit-generic-demo"


def upload_script(client):
    """Upload the example through the authenticated object-storage endpoint."""
    boundary = "kanban-" + secrets.token_hex(16)
    source = (Path(__file__).parent / "dashboard.js").read_bytes()
    body = (
        (
            f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="dashboard.js"\r\n'
            "Content-Type: application/javascript\r\n\r\n"
        ).encode()
        + source
        + f"\r\n--{boundary}--\r\n".encode()
    )
    request = urllib.request.Request(
        client.base + "/file?fileType=script",
        data=body,
        method="PUT",
        headers={
            "Authorization": "Bearer " + client.token,
            "Content-Type": "multipart/form-data; boundary=" + boundary,
        },
    )
    with urllib.request.urlopen(request, timeout=30) as response:
        result = json.load(response)
    if result.get("code") != 0:
        raise KanbanError(result.get("message", "Script upload failed"))
    return result["result"]["src"]


def create(token):
    client = KanbanClient(BASE, token)
    existing = client.request(
        "GET", "/app/list", query={"type": 0, "isRelease": "true", "appType": APP_TYPE}
    )
    existing = existing or client.apps(app_type=APP_TYPE)
    if existing:
        app = existing[0]
        pages = client.pages(app["id"])
        if not pages or not app.get("isRelease"):
            raise KanbanError("已有未完成的演示应用，请先删除该应用再重试")
        return {"app_id": app["id"], "page_id": pages[0]["id"], "reused": True}

    src = upload_script(client)
    group = client.request("POST", "/widgetGroups", body={"name": "通用示例"})
    widget = client.request(
        "POST",
        "/widgets/create",
        body={
            "name": "生产运营总览",
            "widgetName": "DemoDashboard",
            "groupId": group["id"],
            "groupName": "通用示例",
            "src": src,
            "propertiesString": "{}",
            "metaString": json.dumps(
                {"format": "custom-element", "runtime": "vue2", "tag": "hqit-demo-dashboard"}
            ),
        },
    )
    app = client.create_app("通用生产看板", app_type=APP_TYPE, comment="内置模拟数据")
    page = client.create_page(app["id"], "生产运营总览", title="生产运营总览")
    client.place(page["id"], widget["id"])
    client.request("PUT", "/app", query={"appId": app["id"]}, body={**app, "homeUrl": page["id"]})
    client.publish(app["id"])
    client.request(
        "PUT",
        "/app",
        query={"appId": app["id"]},
        body={**app, "homeUrl": page["id"], "isRelease": True},
    )
    return {"app_id": app["id"], "page_id": page["id"], "reused": False}


def main():
    password = os.environ.get("KANBAN_ADMIN_PASSWORD") or getpass.getpass("Admin password: ")
    client = KanbanClient(BASE, "")
    token = client.request("POST", "/auth/login", body={"username": "admin", "password": password})[
        "access_token"
    ]
    result = create(token)
    viewer = os.environ.get("KANBAN_VIEWER_URL", "http://127.0.0.1:9081").rstrip("/")
    result["viewer_url"] = viewer + "/#/app/" + urllib.parse.quote(result["page_id"])
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
