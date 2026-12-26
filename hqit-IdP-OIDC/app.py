"""
超轻量 OIDC IdP：Discovery + 授权码/PKCE + userinfo。
不做 SAML、不做 password grant、不做探活。
"""
from __future__ import annotations

import hashlib
import os
import secrets
import time
from pathlib import Path
from typing import Dict, List, Optional
from urllib.parse import parse_qs, urlencode

import jwt
from fastapi import FastAPI, Form, HTTPException, Request
from fastapi.responses import HTMLResponse, JSONResponse, RedirectResponse
from fastapi.staticfiles import StaticFiles

ISSUER = os.environ.get("IDP_ISSUER", "http://127.0.0.1:8090").rstrip("/")
COOKIE = "hqit_idp_sid"
CODE_TTL = 120
TOKEN_TTL = 36000
SESSION_TTL = 8 * 3600

ROOT = os.path.dirname(__file__)
app = FastAPI(title="hqit-IdP-OIDC", docs_url=None, redoc_url=None)
app.mount("/static", StaticFiles(directory=os.path.join(ROOT, "static")), name="static")

LOGIN_HTML = Path(ROOT, "templates", "login.html").read_text(encoding="utf-8")


def _app_version() -> str:
    ver = "0.1.0"
    build = "0"
    try:
        ver = Path(ROOT, "VERSION").read_text(encoding="utf-8").strip() or ver
    except OSError:
        pass
    try:
        build = Path(ROOT, "build_number").read_text(encoding="utf-8").strip() or build
    except OSError:
        pass
    return f"v{ver}.{build}"


PANELION_LOGIN = Path(ROOT, "templates", "panelion.html").read_text(encoding="utf-8")


def _login_page(err: str, nxt: str, status: int = 200) -> HTMLResponse:
    safe = nxt.replace("&", "&amp;").replace('"', "&quot;")
    client = parse_qs(nxt).get("client_id", [""])[0]
    template = PANELION_LOGIN if client == "kanban" and client in CLIENTS else LOGIN_HTML
    return HTMLResponse(
        template.replace("__ERR__", err)
        .replace("__NEXT__", safe)
        .replace("__VERSION__", _app_version()),
        status_code=status,
    )


def _b64url(raw: bytes) -> str:
    import base64

    return base64.urlsafe_b64encode(raw).decode("ascii").rstrip("=")


def _secret() -> str:
    path = os.path.join(os.path.dirname(__file__), ".idp_secret")
    env = os.environ.get("IDP_SECRET", "")
    if env:
        return env
    if os.path.isfile(path):
        return Path(path).read_text(encoding="utf-8").strip()
    value = secrets.token_urlsafe(32)
    with open(path, "w", encoding="utf-8") as fh:
        fh.write(value)
    os.chmod(path, 0o600)
    return value


def _parse_users() -> Dict[str, str]:
    raw = os.environ.get("IDP_USERS", "").strip()
    users: Dict[str, str] = {}
    if not raw:
        return users
    for item in raw.split(","):
        if ":" not in item:
            continue
        name, password = item.split(":", 1)
        name = name.strip()
        if name:
            users[name] = password
    return users


def _parse_clients() -> Dict[str, List[str]]:
    raw = os.environ.get(
        "IDP_CLIENTS",
        "kanban:http://127.0.0.1:9081/flexible-kanban/auth/sso/callback",
    )
    clients: Dict[str, List[str]] = {}
    for item in raw.split(";"):
        item = item.strip()
        if not item or ":" not in item:
            continue
        client_id, uris = item.split(":", 1)
        redirects = [u.strip() for u in uris.split(",") if u.strip()]
        if client_id.strip() and redirects:
            clients[client_id.strip()] = redirects
    return clients


USERS = _parse_users()
CLIENTS = _parse_clients()
SECRET = _secret()
BOOT_PASSWORD = ""

if not USERS:
    BOOT_PASSWORD = secrets.token_urlsafe(16).replace("-", "").replace("_", "")[:20]
    USERS["admin"] = BOOT_PASSWORD

sessions: Dict[str, dict] = {}
codes: Dict[str, dict] = {}
tokens: Dict[str, dict] = {}


def _now() -> int:
    return int(time.time())


def _gc() -> None:
    now = _now()
    for store in (sessions, codes, tokens):
        dead = [k for k, v in store.items() if v.get("exp", 0) < now]
        for k in dead:
            store.pop(k, None)


def _session_user(request: Request) -> Optional[str]:
    sid = request.cookies.get(COOKIE)
    if not sid:
        return None
    item = sessions.get(sid)
    if not item or item["exp"] < _now():
        sessions.pop(sid, None)
        return None
    return item["username"]


def _pkce_ok(verifier: str, challenge: str) -> bool:
    digest = hashlib.sha256(verifier.encode("ascii")).digest()
    return secrets.compare_digest(_b64url(digest), challenge)


@app.on_event("startup")
def startup() -> None:
    if BOOT_PASSWORD:
        print("hqit-IdP-OIDC seeded admin password:", BOOT_PASSWORD)
        print("set IDP_USERS=admin:yourpassword to choose your own")


@app.get("/.well-known/openid-configuration")
def discovery() -> dict:
    return {
        "issuer": ISSUER,
        "authorization_endpoint": ISSUER + "/authorize",
        "token_endpoint": ISSUER + "/token",
        "userinfo_endpoint": ISSUER + "/userinfo",
        "end_session_endpoint": ISSUER + "/logout",
        "response_types_supported": ["code"],
        "grant_types_supported": ["authorization_code"],
        "code_challenge_methods_supported": ["S256"],
        "scopes_supported": ["openid", "profile", "email"],
        "subject_types_supported": ["public"],
        "id_token_signing_alg_values_supported": ["HS256"],
        "token_endpoint_auth_methods_supported": ["none", "client_secret_post"],
    }


@app.get("/authorize")
def authorize(
    request: Request,
    response_type: str = "",
    client_id: str = "",
    redirect_uri: str = "",
    state: str = "",
    nonce: str = "",
    scope: str = "openid",
    code_challenge: str = "",
    code_challenge_method: str = "",
):
    _gc()
    if response_type != "code":
        raise HTTPException(400, "response_type must be code")
    redirects = CLIENTS.get(client_id)
    if not redirects or redirect_uri not in redirects:
        raise HTTPException(400, "unknown client or redirect_uri")
    if code_challenge_method != "S256" or not code_challenge:
        raise HTTPException(400, "PKCE S256 required")
    user = _session_user(request)
    if not user:
        return _login_page("", request.url.query)
    code = secrets.token_urlsafe(24)
    codes[code] = {
        "username": user,
        "client_id": client_id,
        "redirect_uri": redirect_uri,
        "challenge": code_challenge,
        "nonce": nonce,
        "scope": scope,
        "exp": _now() + CODE_TTL,
    }
    q = {"code": code}
    if state:
        q["state"] = state
    sep = "&" if "?" in redirect_uri else "?"
    return RedirectResponse(redirect_uri + sep + urlencode(q), status_code=302)


@app.post("/login")
def login(
    username: str = Form(...),
    password: str = Form(...),
    next: str = Form(""),
):
    expected = USERS.get(username)
    if expected is None or not secrets.compare_digest(
        expected.encode("utf-8"), password.encode("utf-8")
    ):
        return _login_page("用户名或密码错误", next, 401)
    sid = secrets.token_urlsafe(24)
    sessions[sid] = {"username": username, "exp": _now() + SESSION_TTL}
    resp = RedirectResponse("/authorize?" + next, status_code=302)
    resp.set_cookie(
        COOKIE, sid, httponly=True, samesite="lax",
        max_age=SESSION_TTL, secure=ISSUER.startswith("https://"),
    )
    return resp


@app.post("/token")
async def token(request: Request):
    _gc()
    form = await request.form()
    if form.get("grant_type") != "authorization_code":
        raise HTTPException(400, "unsupported grant_type")
    code = str(form.get("code") or "")
    verifier = str(form.get("code_verifier") or "")
    redirect_uri = str(form.get("redirect_uri") or "")
    client_id = str(form.get("client_id") or "")
    item = codes.pop(code, None)
    if not item or item["exp"] < _now():
        raise HTTPException(400, "invalid code")
    if item["client_id"] != client_id or item["redirect_uri"] != redirect_uri:
        raise HTTPException(400, "client/redirect mismatch")
    if not _pkce_ok(verifier, item["challenge"]):
        raise HTTPException(400, "invalid code_verifier")
    username = item["username"]
    access = secrets.token_urlsafe(32)
    now = _now()
    tokens[access] = {"username": username, "client_id": client_id, "exp": now + TOKEN_TTL}
    id_token = jwt.encode(
        {
            "iss": ISSUER,
            "sub": username,
            "aud": client_id,
            "iat": now,
            "exp": now + TOKEN_TTL,
            **({"nonce": item["nonce"]} if item.get("nonce") else {}),
            "preferred_username": username,
            "username": username,
            "name": username,
        },
        SECRET,
        algorithm="HS256",
    )
    return JSONResponse(
        {
            "access_token": access,
            "token_type": "Bearer",
            "expires_in": TOKEN_TTL,
            "id_token": id_token,
            "scope": item.get("scope") or "openid profile email",
        }
    )


@app.get("/userinfo")
def userinfo(request: Request):
    header = request.headers.get("Authorization") or ""
    if not header.lower().startswith("bearer "):
        raise HTTPException(401, "missing bearer token")
    item = tokens.get(header.split(" ", 1)[1].strip())
    if not item or item["exp"] < _now():
        raise HTTPException(401, "invalid token")
    name = item["username"]
    return {
        "sub": name,
        "preferred_username": name,
        "username": name,
        "name": name,
    }


@app.get("/logout")
def logout():
    resp = RedirectResponse(ISSUER, status_code=302)
    resp.delete_cookie(COOKIE)
    return resp


@app.get("/")
def root():
    return {"issuer": ISSUER, "clients": list(CLIENTS)}
