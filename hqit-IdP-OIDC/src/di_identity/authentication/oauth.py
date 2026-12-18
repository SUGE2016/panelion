"""Public OAuth clients and resource-scoped authorization, independent of any product."""

import hashlib
import json
import os
import re
import secrets
from ipaddress import IPv6Address
from urllib.parse import urlsplit, urlencode
from fastapi import HTTPException
from psycopg.types.json import Jsonb
from ..configuration import ISSUER, COOKIE
from ..infrastructure.persistence import connect
from ..infrastructure.cryptography import digest, now, b64

RESOURCES = json.loads(os.environ.get("IDP_OAUTH_RESOURCES_JSON", "{}"))


def fail(code="invalid_request", status=400):
    raise HTTPException(status, code)


def redirect_origin(uri):
    # Only a canonical origin may enter the consent page's CSP.
    p = urlsplit(uri)
    host = p.hostname
    if not host or p.username is not None or p.password is not None or p.fragment:
        raise ValueError("Invalid redirect")
    if ":" in host:
        if "%" in host:
            raise ValueError("Invalid IPv6 host")
        host = f"[{IPv6Address(host)}]"
    else:
        host = host.encode("idna").decode("ascii")
        if not re.fullmatch(r"[a-zA-Z0-9.-]+", host):
            raise ValueError("Invalid redirect host")
    port = f":{p.port}" if p.port is not None else ""
    return f"{p.scheme}://{host}{port}"


def redirect_ok(uri):
    if not isinstance(uri, str) or len(uri) > 2048:
        return False
    try:
        p = urlsplit(uri)
        redirect_origin(uri)
        return p.scheme == "https" or (
            p.scheme == "http" and p.hostname in ("127.0.0.1", "::1", "localhost")
        )
    except ValueError:
        return False


def register(body, source):
    redirects = body.get("redirect_uris", [])
    if (
        not isinstance(redirects, list)
        or not 1 <= len(redirects) <= 5
        or not all(redirect_ok(v) for v in redirects)
    ):
        fail("invalid_redirect_uri")
    grants = body.get("grant_types", ["authorization_code", "refresh_token"])
    if (
        body.get("token_endpoint_auth_method", "none") != "none"
        or not isinstance(grants, list)
        or not all(isinstance(g, str) for g in grants)
        or set(grants) not in ({"authorization_code"}, {"authorization_code", "refresh_token"})
    ):
        fail("invalid_client_metadata")
    if body.get("response_types", ["code"]) != ["code"]:
        fail("invalid_client_metadata")
    name = body.get("client_name", "MCP client")
    if not isinstance(name, str) or not 1 <= len(name) <= 120:
        fail("invalid_client_metadata")
    client_id = secrets.token_urlsafe(24)
    with connect() as db:
        # Serializes quota checks across workers without retaining request addresses.
        db.execute("SELECT pg_advisory_xact_lock(714001)")
        count = db.execute(
            "SELECT count(*) AS n FROM identity_oauth_client WHERE registration_source=%s AND created_at>%s",
            (digest(source), now() - 3600),
        ).fetchone()["n"]
        total = db.execute("SELECT count(*) AS n FROM identity_oauth_client").fetchone()["n"]
        if count >= 20 or total >= 1000:
            fail("registration_limit", 429)
        db.execute(
            "INSERT INTO identity_oauth_client VALUES(%s,%s,%s,%s,%s)",
            (client_id, name, Jsonb(redirects), now(), digest(source)),
        )
    return dict(
        client_id=client_id,
        client_name=name,
        redirect_uris=redirects,
        token_endpoint_auth_method="none",
        grant_types=["authorization_code", "refresh_token"],
        response_types=["code"],
        client_id_issued_at=now(),
    )


def authorization(query):
    if len(urlencode(query)) > 8192:
        fail()
    q = {
        k: str(query.get(k, ""))
        for k in (
            "client_id",
            "redirect_uri",
            "response_type",
            "code_challenge",
            "code_challenge_method",
            "scope",
            "state",
            "resource",
        )
    }
    with connect() as db:
        client = db.execute(
            "SELECT * FROM identity_oauth_client WHERE id=%s", (q["client_id"],)
        ).fetchone()
    if not client or q["redirect_uri"] not in client["redirect_uris"]:
        fail("invalid_redirect_uri")
    if (
        q["response_type"] != "code"
        or q["code_challenge_method"] != "S256"
        or not re.fullmatch(r"[A-Za-z0-9_-]{43}", q["code_challenge"])
    ):
        fail()
    resource = RESOURCES.get(q["resource"])
    if not resource:
        fail("invalid_target")
    scopes = set(q["scope"].split())
    if not scopes or not scopes <= set(resource["scopes"]):
        fail("invalid_scope")
    if not q["state"] or len(q["state"]) > 512:
        fail()
    q["scope"] = " ".join(sorted(scopes))
    return q, client, resource


def pending(handle):
    with connect() as db:
        row = db.execute(
            "SELECT * FROM identity_oauth_request WHERE digest=%s AND expires_at>%s",
            (digest(handle), now()),
        ).fetchone()
    if not row:
        fail("expired_request")
    return authorization(row["parameters"])


def session(request):
    with connect() as db:
        return db.execute(
            "SELECT a.*,s.sid FROM identity_account a JOIN identity_session s ON a.id=s.account_id WHERE s.digest=%s AND s.expires_at>%s AND a.enabled",
            (digest(request.cookies.get(COOKIE, "")), now()),
        ).fetchone()


def active(db, grant):
    return bool(
        not grant["revoked"]
        and grant["expires_at"] > now()
        and db.execute(
            "SELECT 1 FROM identity_account a JOIN identity_session s ON a.id=s.account_id WHERE a.id=%s AND a.enabled AND s.sid=%s AND s.expires_at>%s",
            (grant["account_id"], grant["sid"], now()),
        ).fetchone()
    )


def tokens(db, grant):
    access, refresh = secrets.token_urlsafe(32), secrets.token_urlsafe(48)
    for value, kind, expiry in [
        (access, "access", now() + 300),
        (refresh, "refresh", grant["expires_at"]),
    ]:
        db.execute(
            "INSERT INTO identity_oauth_token(digest,grant_id,kind,expires_at) VALUES(%s,%s,%s,%s)",
            (digest(value), grant["id"], kind, expiry),
        )
    return dict(
        access_token=access,
        refresh_token=refresh,
        token_type="Bearer",
        expires_in=300,
        scope=grant["scope"],
    )


def exchange(form):
    client_id = str(form.get("client_id", ""))
    resource = str(form.get("resource", ""))
    if resource not in RESOURCES:
        fail("invalid_target")
    with connect() as db:
        if form.get("grant_type") == "authorization_code":
            verifier = str(form.get("code_verifier", ""))
            if not re.fullmatch(r"[A-Za-z0-9._~-]{43,128}", verifier):
                fail("invalid_grant")
            row = db.execute(
                "DELETE FROM identity_oauth_code WHERE digest=%s AND client_id=%s AND redirect_uri=%s AND resource=%s AND challenge=%s AND expires_at>%s RETURNING *",
                (
                    digest(str(form.get("code", ""))),
                    client_id,
                    str(form.get("redirect_uri", "")),
                    resource,
                    b64(hashlib.sha256(verifier.encode()).digest()),
                    now(),
                ),
            ).fetchone()
            if not row:
                fail("invalid_grant")
            grant = dict(
                id=secrets.token_urlsafe(24),
                account_id=row["account_id"],
                sid=row["sid"],
                client_id=client_id,
                resource=resource,
                scope=row["scope"],
                expires_at=now() + 28800,
                revoked=False,
            )
            if not active(db, grant):
                fail("invalid_grant")
            db.execute(
                "INSERT INTO identity_oauth_grant(id,account_id,sid,client_id,resource,scope,expires_at) VALUES(%s,%s,%s,%s,%s,%s,%s)",
                tuple(
                    grant[k]
                    for k in (
                        "id",
                        "account_id",
                        "sid",
                        "client_id",
                        "resource",
                        "scope",
                        "expires_at",
                    )
                ),
            )
            return tokens(db, grant)
        if form.get("grant_type") != "refresh_token":
            fail("unsupported_grant_type")
        # Lock the grant first so concurrent refreshes and replay revocation serialize.
        row = db.execute(
            "SELECT g.* FROM identity_oauth_grant g JOIN identity_oauth_token t ON t.grant_id=g.id WHERE t.digest=%s AND t.kind='refresh' AND g.client_id=%s AND g.resource=%s FOR UPDATE OF g",
            (digest(str(form.get("refresh_token", ""))), client_id, resource),
        ).fetchone()
        if not row:
            fail("invalid_grant")
        token = db.execute(
            "SELECT * FROM identity_oauth_token WHERE digest=%s",
            (digest(str(form.get("refresh_token", ""))),),
        ).fetchone()
        if token["used"]:
            db.execute("UPDATE identity_oauth_grant SET revoked=true WHERE id=%s", (row["id"],))
            db.commit()
            fail("invalid_grant")
        if not active(db, row) or token["expires_at"] <= now():
            fail("invalid_grant")
        if form.get("scope") and str(form["scope"]) != row["scope"]:
            fail("invalid_scope")
        db.execute("UPDATE identity_oauth_token SET used=true WHERE digest=%s", (token["digest"],))
        return tokens(db, row)


def introspect(token, client_id):
    with connect() as db:
        row = db.execute(
            "SELECT g.*,t.expires_at AS token_expiry FROM identity_oauth_token t JOIN identity_oauth_grant g ON g.id=t.grant_id WHERE t.digest=%s AND t.kind='access' AND t.expires_at>%s",
            (digest(token), now()),
        ).fetchone()
        if (
            not row
            or client_id not in RESOURCES.get(row["resource"], {}).get("introspection_clients", [])
            or not active(db, row)
        ):
            return {"active": False}
        return dict(
            active=True,
            iss=ISSUER,
            sub=row["account_id"],
            aud=row["resource"],
            scope=row["scope"],
            client_id=row["client_id"],
            sid=row["sid"],
            exp=row["token_expiry"],
            token_type="Bearer",
        )
