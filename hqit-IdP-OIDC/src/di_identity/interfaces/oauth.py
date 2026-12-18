"""RFC 8414/7591/7662 OAuth HTTP adapter for public clients."""

import secrets
from urllib.parse import urlencode
from fastapi import APIRouter, Request, HTTPException
from fastapi.responses import JSONResponse, RedirectResponse
from psycopg.types.json import Jsonb
from ..authentication import oauth
from ..authentication.client import client_auth, origin
from ..accounts.application import authenticate
from ..configuration import ISSUER, COOKIE, SECURE, CSRF_COOKIE
from ..infrastructure.persistence import connect
from ..infrastructure.cryptography import digest, now
from .login_ui import page

router = APIRouter()


@router.get("/.well-known/oauth-authorization-server")
def metadata():
    return dict(
        issuer=ISSUER,
        authorization_endpoint=ISSUER + "/oauth/authorize",
        token_endpoint=ISSUER + "/oauth/token",
        registration_endpoint=ISSUER + "/oauth/register",
        revocation_endpoint=ISSUER + "/oauth/revoke",
        introspection_endpoint=ISSUER + "/oauth/introspect",
        response_types_supported=["code"],
        grant_types_supported=["authorization_code", "refresh_token"],
        code_challenge_methods_supported=["S256"],
        token_endpoint_auth_methods_supported=["none"],
        scopes_supported=sorted({s for r in oauth.RESOURCES.values() for s in r["scopes"]}),
    )


@router.post("/oauth/register", status_code=201)
async def register(request: Request):
    if not oauth.RESOURCES:
        oauth.fail("registration_disabled", 403)
    try:
        body = await request.json()
    except ValueError:
        oauth.fail("invalid_client_metadata")
    if not isinstance(body, dict):
        oauth.fail("invalid_client_metadata")
    return oauth.register(body, request.client.host)


def consent(request, handle):
    q, client, resource = oauth.pending(handle)
    request.state.consent_origin = oauth.redirect_origin(q["redirect_uri"])
    return page(
        {"request": handle},
        mode="oauth-consent",
        details={
            "client": client["name"],
            "resource": resource["name"],
            "redirect": q["redirect_uri"],
            "scopes": [{"id": s, "label": resource["scopes"][s]} for s in q["scope"].split()],
        },
    )


def check_csrf(request, form):
    origin(request)
    csrf = str(form.pop("csrf", ""))
    if not csrf or not secrets.compare_digest(csrf, request.cookies.get(CSRF_COOKIE, "")):
        oauth.fail("csrf_invalid", 403)


@router.get("/oauth/authorize")
def authorize(request: Request):
    if len(request.query_params.getlist("resource")) != 1:
        oauth.fail("invalid_target")
    q, _, _ = oauth.authorization(dict(request.query_params))
    handle = secrets.token_urlsafe(32)
    with connect() as db:
        db.execute("DELETE FROM identity_oauth_request WHERE expires_at<%s", (now(),))
        db.execute("SELECT pg_advisory_xact_lock(714002)")
        if db.execute("SELECT count(*) AS n FROM identity_oauth_request").fetchone()["n"] >= 1000:
            oauth.fail("temporarily_unavailable", 429)
        db.execute(
            "INSERT INTO identity_oauth_request VALUES(%s,%s,%s)",
            (digest(handle), Jsonb(q), now() + 300),
        )
    if oauth.session(request):
        return consent(request, handle)
    return page({"request": handle}, mode="oauth-login")


@router.post("/oauth/login")
async def login(request: Request):
    form = dict(await request.form())
    check_csrf(request, form)
    handle = str(form.get("request", ""))
    oauth.pending(handle)
    try:
        account = authenticate(form.get("username"), form.get("password"))
    except HTTPException as e:
        if e.status_code not in (401, 429):
            raise
        return page(
            {"request": handle},
            mode="oauth-login",
            error="LOGIN_THROTTLED" if e.status_code == 429 else "INVALID_CREDENTIALS",
            status=e.status_code,
        )
    cookie = secrets.token_urlsafe(32)
    sid = secrets.token_urlsafe(32)
    with connect() as db:
        db.execute(
            "INSERT INTO identity_session(digest,account_id,expires_at,sid) VALUES(%s,%s,%s,%s)",
            (digest(cookie), account["id"], now() + 28800, sid),
        )
    response = consent(request, handle)
    response.set_cookie(COOKIE, cookie, httponly=True, secure=SECURE, samesite="lax", max_age=28800)
    return response


@router.post("/oauth/consent")
async def approve(request: Request):
    form = dict(await request.form())
    check_csrf(request, form)
    handle = str(form.get("request", ""))
    q, _, _ = oauth.pending(handle)
    account = oauth.session(request)
    if not account:
        oauth.fail("login_required", 401)
    with connect() as db:
        row = db.execute(
            "DELETE FROM identity_oauth_request WHERE digest=%s AND expires_at>%s RETURNING digest",
            (digest(handle), now()),
        ).fetchone()
        if not row:
            oauth.fail("expired_request")
        if form.get("decision") != "allow":
            params = {"error": "access_denied", "state": q["state"]}
        else:
            code = secrets.token_urlsafe(32)
            db.execute(
                "INSERT INTO identity_oauth_code VALUES(%s,%s,%s,%s,%s,%s,%s,%s,%s)",
                (
                    digest(code),
                    account["id"],
                    account["sid"],
                    q["client_id"],
                    q["redirect_uri"],
                    q["code_challenge"],
                    q["resource"],
                    q["scope"],
                    now() + 120,
                ),
            )
            params = {"code": code, "state": q["state"]}
    response = RedirectResponse(
        q["redirect_uri"] + ("&" if "?" in q["redirect_uri"] else "?") + urlencode(params), 303
    )
    response.delete_cookie(CSRF_COOKIE)
    return response


@router.post("/oauth/token")
async def token(request: Request):
    form = await request.form()
    if len(form.getlist("resource")) != 1:
        oauth.fail("invalid_target")
    if request.headers.get("authorization"):
        oauth.fail("invalid_client", 401)
    return oauth.exchange(form)


@router.post("/oauth/introspect")
async def introspect(request: Request):
    client_id, _ = client_auth(request)
    form = await request.form()
    return oauth.introspect(str(form.get("token", "")), client_id)


@router.post("/oauth/revoke")
async def revoke(request: Request):
    form = await request.form()
    with connect() as db:
        db.execute(
            "UPDATE identity_oauth_grant SET revoked=true WHERE client_id=%s AND id IN (SELECT grant_id FROM identity_oauth_token WHERE digest=%s)",
            (str(form.get("client_id", "")), digest(str(form.get("token", "")))),
        )
    return JSONResponse({})
