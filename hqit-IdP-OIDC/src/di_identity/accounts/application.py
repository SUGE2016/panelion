import secrets
from fastapi import HTTPException
from ..infrastructure.persistence import connect
from ..infrastructure.cryptography import digest, now, password_hash, DUMMY_HASH


def authenticate(username, password):
    if (
        not isinstance(username, str)
        or not isinstance(password, str)
        or len(username) > 120
        or len(password) > 1024
    ):
        raise HTTPException(401, "INVALID_CREDENTIALS")
    key, stamp = digest(username), now()
    # Commit throttling before password work so failed requests cannot roll it back.
    with connect() as db:
        result = db.execute(
            """INSERT INTO identity_attempt(digest,count,window_start) VALUES(%s,1,%s)
          ON CONFLICT(digest) DO UPDATE SET count=CASE WHEN identity_attempt.window_start<%s THEN 1 ELSE identity_attempt.count+1 END,
          window_start=CASE WHEN identity_attempt.window_start<%s THEN %s ELSE identity_attempt.window_start END RETURNING count""",
            (key, stamp, stamp - 300, stamp - 300, stamp),
        ).fetchone()
    if result["count"] > 10:
        raise HTTPException(429, "LOGIN_THROTTLED")
    with connect() as db:
        account = db.execute(
            "SELECT * FROM identity_account WHERE username=%s", (username,)
        ).fetchone()
    stored = account["password_hash"] if account else DUMMY_HASH
    valid = secrets.compare_digest(password_hash(password, stored.split(":")[0]), stored)
    if not valid or not account or not account["enabled"]:
        raise HTTPException(401, "INVALID_CREDENTIALS")
    with connect() as db:
        db.execute("DELETE FROM identity_attempt WHERE digest=%s", (key,))
    return account
