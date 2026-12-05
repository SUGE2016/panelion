"""SCIM 2.0 Users/Groups subset, with explicit unsupported capability responses."""

import uuid
from fastapi import APIRouter, Request, HTTPException
from fastapi.responses import JSONResponse
from ..authentication.client import client_auth
from ..infrastructure.persistence import connect
from ..infrastructure.cryptography import password_hash
from ..configuration import ISSUER

router = APIRouter(prefix="/scim/v2")
USER = "urn:ietf:params:scim:schemas:core:2.0:User"
GROUP = "urn:ietf:params:scim:schemas:core:2.0:Group"


def authorize(request):
    _, client = client_auth(request)
    if not client.get("allow_account_management") and not (
        request.method == "GET" and client.get("allow_group_read")
    ):
        raise HTTPException(403, "ACCOUNT_MANAGEMENT_REQUIRED")


def user(row):
    return {
        "schemas": [USER],
        "id": row["id"],
        "userName": row["username"],
        "displayName": row.get("display_name") or row["username"],
        "active": row["enabled"],
        "meta": {
            "resourceType": "User",
            "version": 'W/"' + str(row["version"]) + '"',
            "location": ISSUER + "/scim/v2/Users/" + row["id"],
        },
    }


def listing(items, total, start):
    return {
        "schemas": ["urn:ietf:params:scim:api:messages:2.0:ListResponse"],
        "totalResults": total,
        "startIndex": start,
        "itemsPerPage": len(items),
        "Resources": items,
    }


@router.get("/ServiceProviderConfig")
def config(request: Request):
    authorize(request)
    return {
        "schemas": ["urn:ietf:params:scim:schemas:core:2.0:ServiceProviderConfig"],
        "patch": {"supported": False},
        "bulk": {"supported": False, "maxOperations": 0, "maxPayloadSize": 0},
        "filter": {"supported": False, "maxResults": 100},
        "changePassword": {"supported": False},
        "sort": {"supported": False},
        "etag": {"supported": True},
        "authenticationSchemes": [
            {
                "type": "httpbasic",
                "name": "Service client",
                "description": "Registered confidential management client",
                "primary": True,
            }
        ],
    }


@router.get("/Users")
def users(request: Request, startIndex: int = 1, count: int = 100):
    authorize(request)
    if request.query_params.get("filter") or request.query_params.get("sortBy"):
        raise HTTPException(400, "UNSUPPORTED_QUERY")
    if startIndex < 1 or count < 0 or count > 100:
        raise HTTPException(400, "INVALID_PAGE")
    with connect() as db:
        total = db.execute("SELECT count(*) AS n FROM identity_account").fetchone()["n"]
        rows = db.execute(
            "SELECT id,username,display_name,enabled,version FROM identity_account ORDER BY username LIMIT %s OFFSET %s",
            (count, startIndex - 1),
        ).fetchall()
    return listing([user(row) for row in rows], total, startIndex)


@router.get("/Users/{id}")
def get_user(id: str, request: Request):
    authorize(request)
    with connect() as db:
        row = db.execute("SELECT * FROM identity_account WHERE id=%s", (id,)).fetchone()
    if not row:
        raise HTTPException(404, "USER_NOT_FOUND")
    value = user(row)
    with connect() as db:
        value["groups"] = [
            {"value": g["id"], "display": g["display_name"]}
            for g in db.execute(
                "SELECT g.id,g.display_name FROM identity_group g JOIN identity_group_member m ON m.group_id=g.id WHERE m.account_id=%s ORDER BY g.id",
                (id,),
            ).fetchall()
        ]
    return JSONResponse(
        value, media_type="application/scim+json", headers={"ETag": value["meta"]["version"]}
    )


@router.post("/Users")
async def create(request: Request):
    authorize(request)
    body = await request.json()
    name = body.get("userName")
    password = body.get("password")
    display = body.get("displayName", name)
    active = body.get("active", True)
    if (
        USER not in body.get("schemas", [])
        or not isinstance(name, str)
        or not 1 <= len(name) <= 120
        or not isinstance(password, str)
        or not 12 <= len(password) <= 1024
        or not isinstance(display, str)
        or len(display) > 160
        or type(active) is not bool
    ):
        raise HTTPException(400, "INVALID_USER")
    id = str(uuid.uuid4())
    with connect() as db:
        if db.execute("SELECT id FROM identity_account WHERE username=%s", (name,)).fetchone():
            raise HTTPException(409, "USERNAME_EXISTS")
        row = db.execute(
            "INSERT INTO identity_account(id,username,password_hash,display_name,enabled) VALUES(%s,%s,%s,%s,%s) RETURNING *",
            (id, name, password_hash(password), display, active),
        ).fetchone()
    value = user(row)
    with connect() as db:
        value["groups"] = [
            {"value": g["id"], "display": g["display_name"]}
            for g in db.execute(
                "SELECT g.id,g.display_name FROM identity_group g JOIN identity_group_member m ON m.group_id=g.id WHERE m.account_id=%s ORDER BY g.id",
                (id,),
            ).fetchall()
        ]
    return JSONResponse(
        value,
        status_code=201,
        media_type="application/scim+json",
        headers={"Location": value["meta"]["location"], "ETag": value["meta"]["version"]},
    )


@router.put("/Users/{id}")
async def replace(id: str, request: Request):
    authorize(request)
    body = await request.json()
    if body.get("password") is not None:
        raise HTTPException(400, "USE_CREDENTIAL_ADMINISTRATION")
    with connect() as db:
        row = db.execute("SELECT * FROM identity_account WHERE id=%s FOR UPDATE", (id,)).fetchone()
        if not row:
            raise HTTPException(404, "USER_NOT_FOUND")
        if request.headers.get("if-match") != 'W/"' + str(row["version"]) + '"':
            raise HTTPException(412, "VERSION_CONFLICT")
        if (
            USER not in body.get("schemas", [])
            or body.get("userName") != row["username"]
            or type(body.get("active")) is not bool
            or not isinstance(body.get("displayName"), str)
            or len(body["displayName"]) > 160
        ):
            raise HTTPException(400, "INVALID_USER")
        row = db.execute(
            "UPDATE identity_account SET display_name=%s,enabled=%s,version=version+1 WHERE id=%s RETURNING *",
            (body["displayName"], body["active"], id),
        ).fetchone()
        if not body["active"]:
            for table in ["identity_session", "identity_code", "identity_token"]:
                db.execute("DELETE FROM " + table + " WHERE account_id=%s", (id,))
    value = user(row)
    with connect() as db:
        value["groups"] = [
            {"value": g["id"], "display": g["display_name"]}
            for g in db.execute(
                "SELECT g.id,g.display_name FROM identity_group g JOIN identity_group_member m ON m.group_id=g.id WHERE m.account_id=%s ORDER BY g.id",
                (id,),
            ).fetchall()
        ]
    return JSONResponse(
        value, media_type="application/scim+json", headers={"ETag": value["meta"]["version"]}
    )


@router.get("/Groups")
def groups(request: Request, startIndex: int = 1, count: int = 100):
    authorize(request)
    if startIndex < 1 or count < 0 or count > 100 or request.query_params.get("filter"):
        raise HTTPException(400, "UNSUPPORTED_QUERY")
    with connect() as db:
        total = db.execute("SELECT count(*) AS n FROM identity_group").fetchone()["n"]
        rows = db.execute(
            "SELECT * FROM identity_group ORDER BY display_name LIMIT %s OFFSET %s",
            (count, startIndex - 1),
        ).fetchall()
        items = [
            {
                "schemas": [GROUP],
                "id": row["id"],
                "displayName": row["display_name"],
                "members": [
                    {"value": m["account_id"]}
                    for m in db.execute(
                        "SELECT account_id FROM identity_group_member WHERE group_id=%s",
                        (row["id"],),
                    ).fetchall()
                ],
                "meta": {"resourceType": "Group", "version": 'W/"' + str(row["version"]) + '"'},
            }
            for row in rows
        ]
    return listing(items, total, startIndex)


def group_body(body):
    if (
        GROUP not in body.get("schemas", [])
        or not isinstance(body.get("displayName"), str)
        or not 0 < len(body["displayName"]) <= 160
        or not isinstance(body.get("members", []), list)
        or len(body.get("members", [])) > 500
    ):
        raise HTTPException(400, "INVALID_GROUP")
    ids = [m.get("value") for m in body.get("members", []) if isinstance(m, dict)]
    if (
        len(ids) != len(body.get("members", []))
        or any(not isinstance(id, str) or not 0 < len(id) <= 36 for id in ids)
        or len(set(ids)) != len(ids)
    ):
        raise HTTPException(400, "INVALID_MEMBERS")
    return ids


def group_value(row, ids):
    return {
        "schemas": [GROUP],
        "id": row["id"],
        "displayName": row["display_name"],
        "members": [{"value": id} for id in ids],
        "meta": {
            "resourceType": "Group",
            "version": 'W/"' + str(row["version"]) + '"',
            "location": ISSUER + "/scim/v2/Groups/" + row["id"],
        },
    }


def members(db, id, ids):
    for account in ids:
        if not db.execute("SELECT id FROM identity_account WHERE id=%s", (account,)).fetchone():
            raise HTTPException(400, "UNKNOWN_MEMBER")
    db.execute("DELETE FROM identity_group_member WHERE group_id=%s", (id,))
    for account in ids:
        db.execute("INSERT INTO identity_group_member VALUES(%s,%s)", (id, account))


@router.get("/Groups/{id}")
def get_group(id: str, request: Request):
    authorize(request)
    with connect() as db:
        row = db.execute("SELECT * FROM identity_group WHERE id=%s", (id,)).fetchone()
        if not row:
            raise HTTPException(404, "GROUP_NOT_FOUND")
        ids = [
            r["account_id"]
            for r in db.execute(
                "SELECT account_id FROM identity_group_member WHERE group_id=%s ORDER BY account_id",
                (id,),
            ).fetchall()
        ]
    value = group_value(row, ids)
    return JSONResponse(
        value, media_type="application/scim+json", headers={"ETag": value["meta"]["version"]}
    )


@router.post("/Groups")
async def create_group(request: Request):
    authorize(request)
    body = await request.json()
    ids = group_body(body)
    id = str(uuid.uuid4())
    with connect() as db:
        row = db.execute(
            "INSERT INTO identity_group(id,display_name) VALUES(%s,%s) RETURNING *",
            (id, body["displayName"]),
        ).fetchone()
        members(db, id, ids)
    value = group_value(row, ids)
    return JSONResponse(
        value,
        status_code=201,
        media_type="application/scim+json",
        headers={"Location": value["meta"]["location"], "ETag": value["meta"]["version"]},
    )


@router.put("/Groups/{id}")
async def replace_group(id: str, request: Request):
    authorize(request)
    body = await request.json()
    ids = group_body(body)
    with connect() as db:
        row = db.execute("SELECT * FROM identity_group WHERE id=%s FOR UPDATE", (id,)).fetchone()
        if not row:
            raise HTTPException(404, "GROUP_NOT_FOUND")
        if request.headers.get("if-match") != 'W/"' + str(row["version"]) + '"':
            raise HTTPException(412, "VERSION_CONFLICT")
        row = db.execute(
            "UPDATE identity_group SET display_name=%s,version=version+1 WHERE id=%s RETURNING *",
            (body["displayName"], id),
        ).fetchone()
        members(db, id, ids)
    value = group_value(row, ids)
    return JSONResponse(
        value, media_type="application/scim+json", headers={"ETag": value["meta"]["version"]}
    )
