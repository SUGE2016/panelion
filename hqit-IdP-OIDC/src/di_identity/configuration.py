import os
import json
import hashlib
from pathlib import Path
from urllib.parse import urlsplit
from cryptography.hazmat.primitives import serialization

ISSUER = os.environ["IDP_ISSUER"].rstrip("/")
CLIENTS = (
    json.loads(Path(os.environ["IDP_CLIENTS_FILE"]).read_text())
    if os.environ.get("IDP_CLIENTS_FILE")
    else json.loads(os.environ["IDP_CLIENTS_JSON"])
)
FORM_TARGETS = " ".join(
    sorted(
        {
            urlsplit(uri).scheme + "://" + urlsplit(uri).netloc
            for client in CLIENTS.values()
            for uri in client["redirect_uris"]
        }
    )
)
COOKIE = os.environ.get("IDP_SESSION_COOKIE", "hqit_idp_sid")
CSRF_COOKIE = os.environ.get("IDP_CSRF_COOKIE", "hqit_idp_csrf")
KEY = serialization.load_pem_private_key(
    Path(os.environ["IDP_SIGNING_KEY_FILE"]).read_bytes(), password=None
)
PUBLIC = KEY.public_key()
KID = hashlib.sha256(
    PUBLIC.public_bytes(serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo)
).hexdigest()[:24]
SECURE = ISSUER.startswith("https://")
if not SECURE and os.environ.get("IDP_ALLOW_LOCAL_HTTP") != "true":
    raise RuntimeError("HTTPS issuer required")
