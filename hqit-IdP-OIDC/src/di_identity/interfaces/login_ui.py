"""Identity-owned login and logout view. Uses the inherited Vue login design."""

import json
import os
import secrets
from pathlib import Path
from fastapi.responses import HTMLResponse
from ..configuration import CLIENTS, SECURE, CSRF_COOKIE

UI_ROOT = Path(os.environ.get("IDP_UI_DIR", str(Path(__file__).resolve().parents[3] / "ui/dist")))


def page(fields, mode="login", error="", status=200, details=None):
    csrf = secrets.token_urlsafe(32)
    panelion = mode == "login" and fields.get("client_id") == "kanban" and "kanban" in CLIENTS
    context = json.dumps(
        {
            "panelion": panelion,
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
