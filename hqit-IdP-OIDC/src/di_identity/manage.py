"""Account provisioning from a mounted private JSON file. No passwords in command arguments."""

import argparse
import json
from pathlib import Path
from .infrastructure.persistence import connect
from .infrastructure.cryptography import password_hash

parser = argparse.ArgumentParser()
parser.add_argument("action", choices=["bootstrap", "import-legacy", "set-password", "disable"])
parser.add_argument("--file", required=True)
args = parser.parse_args()
items = json.loads(Path(args.file).read_text())
with connect() as db:
    for item in items:
        if args.action == "import-legacy":
            if item["id"] != item["username"] or not 1 <= len(item["id"]) <= 120:
                raise ValueError(
                    "Legacy subject must equal the original username (1-120 characters)"
                )
            if not item.get("password"):
                raise ValueError("Legacy password is required")
            db.execute(
                "INSERT INTO identity_account(id,username,password_hash,display_name) VALUES(%s,%s,%s,%s)",
                (
                    item["id"],
                    item["username"],
                    password_hash(item["password"]),
                    item.get("display_name", item["username"]),
                ),
            )
        elif args.action == "bootstrap":
            db.execute(
                "INSERT INTO identity_account(id,username,password_hash) VALUES(%s,%s,%s) ON CONFLICT(id) DO NOTHING",
                (item["id"], item["username"], password_hash(item["password"])),
            )
        elif args.action == "set-password":
            if len(item["password"]) < 12:
                raise ValueError("Password must contain at least 12 characters")
            db.execute(
                "UPDATE identity_account SET password_hash=%s WHERE id=%s",
                (password_hash(item["password"]), item["id"]),
            )
            db.execute("DELETE FROM identity_session WHERE account_id=%s", (item["id"],))
            db.execute("DELETE FROM identity_token WHERE account_id=%s", (item["id"],))
            db.execute("DELETE FROM identity_code WHERE account_id=%s", (item["id"],))
            db.execute("DELETE FROM identity_oidc_refresh WHERE account_id=%s", (item["id"],))
        else:
            db.execute("UPDATE identity_account SET enabled=false WHERE id=%s", (item["id"],))
