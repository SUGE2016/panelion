import base64
import secrets
import re
from urllib.parse import urlencode
from fastapi import HTTPException
from ..configuration import CLIENTS, ISSUER


def client_auth(request, form=None):
    header = request.headers.get("authorization", "")
    if not header.startswith("Basic "):
        client = CLIENTS.get(form.get("client_id")) if form is not None else None
        method = client.get("token_endpoint_auth_method") if client else None
        if method == "none" and not form.get("client_secret"):
            return form["client_id"], client
        if method == "client_secret_post" and secrets.compare_digest(
            str(form.get("client_secret", "")), client["secret"]
        ):
            return form["client_id"], client
        raise HTTPException(401, "INVALID_CLIENT")
    try:
        from urllib.parse import unquote_plus

        name, secret = base64.b64decode(header[6:], validate=True).decode().split(":", 1)
        name, secret = unquote_plus(name), unquote_plus(secret)
    except Exception as error:
        raise HTTPException(401, "INVALID_CLIENT") from error
    client = CLIENTS.get(name)
    if (
        not client
        or client.get("token_endpoint_auth_method", "client_secret_basic") != "client_secret_basic"
        or not secrets.compare_digest(secret, client.get("secret", ""))
    ):
        raise HTTPException(401, "INVALID_CLIENT")
    return name, client


def auth_request(query):
    q = dict(query)
    client = CLIENTS.get(q.get("client_id"))
    if not client or q.get("redirect_uri") not in client["redirect_uris"]:
        raise HTTPException(400, "INVALID_REDIRECT_URI")
    if (
        q.get("response_type") != "code"
        or q.get("code_challenge_method") != "S256"
        or not re.fullmatch(r"[A-Za-z0-9_-]{43}", q.get("code_challenge", ""))
    ):
        raise HTTPException(400, "PKCE_S256_REQUIRED")
    if "openid" not in q.get("scope", "").split() or not set(q["scope"].split()) <= {
        "openid",
        "profile",
    }:
        raise HTTPException(400, "INVALID_SCOPE")
    q.setdefault("nonce", "")
    if not q.get("state") or len(urlencode(q)) > 8192:
        raise HTTPException(400, "INVALID_REQUEST")
    return q


def origin(request):
    supplied = request.headers.get("origin")
    if supplied != ISSUER:
        raise HTTPException(403, "ORIGIN_REQUIRED")
