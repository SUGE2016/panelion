"""Identity-owned login and logout view. Uses the inherited Vue login design."""

import json
import http.client
from urllib.parse import urlsplit
from fastapi import APIRouter
import os
import secrets
from pathlib import Path
from fastapi.responses import HTMLResponse
from ..configuration import CLIENTS, SECURE, CSRF_COOKIE

UI_ROOT = Path(os.environ.get("IDP_UI_DIR", str(Path(__file__).resolve().parents[3] / "ui/dist")))


router = APIRouter()


@router.get("/login-brand/{client_id}")
def login_brand(client_id: str):
    # Only the operator-configured endpoint receives an anonymous GET. No redirects or browser headers.
    url = CLIENTS.get(client_id, {}).get("branding_url")
    if not url:
        return {}
    try:
        u = urlsplit(url)
        if not u.hostname or u.username or u.password or u.fragment:
            return {}
        if u.scheme == "https":
            connection = http.client.HTTPSConnection(u.hostname, u.port, timeout=2)
        elif not SECURE and u.scheme == "http" and u.hostname in ("127.0.0.1", "localhost", "::1"):
            connection = http.client.HTTPConnection(u.hostname, u.port, timeout=2)
        else:
            return {}
        try:
            connection.request("GET", u.path + ("?" + u.query if u.query else ""))
            response = connection.getresponse()
            if response.status != 200:
                return {}
            data = json.loads(response.read(9 * 1024 * 1024))
            if not isinstance(data, dict):
                return {}
            return {
                k: v
                for k, v in data.items()
                if isinstance(v, str)
                and (
                    (k == "name" and 0 < len(v) <= 48)
                    or (
                        k in ("background", "logo", "favicon")
                        and v.startswith("data:image/png;base64,")
                    )
                )
            }
        finally:
            connection.close()
    except (OSError, ValueError, http.client.HTTPException):
        return {}


def page(fields, mode="login", error="", status=200, details=None):
    csrf = secrets.token_urlsafe(32)
    panelion = mode == "login" and fields.get("client_id") == "kanban" and "kanban" in CLIENTS
    context = json.dumps(
        {
            "panelion": panelion,
            "brand": mode in ("login", "logout")
            and not panelion
            and bool(CLIENTS.get(fields.get("client_id"), {}).get("branding_url")),
            "fields": dict(fields),
            "csrf": csrf,
            "mode": mode,
            "error": error,
            "details": details or {},
            "cancelUrl": fields.get("post_logout_redirect_uri", "") if mode == "logout" else "",
        },
        ensure_ascii=True,
    ).replace("<", "\\u003c")
    template = (UI_ROOT / "index.html").read_text()
    if panelion:
        template = template.replace("<title>hqit IdP</title>", "<title>统一登录 · Panelion</title>")
    response = HTMLResponse(
        template.replace(
            "<!--IDENTITY_CONTEXT-->",
            '<script type="application/json" id="identity-context">' + context + "</script>",
        ),
        status_code=status,
    )
    response.set_cookie(
        CSRF_COOKIE, csrf, httponly=True, secure=SECURE, samesite="lax", max_age=300
    )
    return response
