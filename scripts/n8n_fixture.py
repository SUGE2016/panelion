"""Disposable n8n for the contract test. Requires Docker on the local host."""

import hashlib
import json
import os
import secrets
import subprocess
import time
import urllib.error
import urllib.request
import uuid
from contextlib import contextmanager
from pathlib import Path
from tempfile import TemporaryDirectory

IMAGE = "n8nio/n8n@sha256:159f0a34add1ebc16dfc788997f2c2d7efafc505527ce735564245520df7d7b4"
# A first start initializes the credential key before the CLI imports the workflow.
START = """
n8n start &
pid=$!
for i in $(seq 1 120); do
  wget -Y off -qO- http://127.0.0.1:5678/healthz/readiness >/dev/null && break
  sleep 1
done
kill -TERM "$pid"
wait "$pid" || true
n8n import:credentials --input=/seed/credential.json
n8n import:workflow --input=/seed/flow.json
n8n publish:workflow --id=panelionTestFlow
echo panelion-fixture-published
exec n8n start
"""


def seed(base):
    handler = str(uuid.uuid4())
    secret = secrets.token_urlsafe(32)
    auth = {
        "id": "panelionAuthTest",
        "name": "Panelion test",
        "type": "httpHeaderAuth",
        "data": {"name": "Authorization", "value": "Bearer " + secret},
    }
    flow = {
        "id": "panelionTestFlow",
        "name": "Panelion double",
        "active": False,
        "settings": {"executionOrder": "v1"},
        "nodes": [
            {
                "id": str(uuid.uuid4()),
                "name": "Webhook",
                "type": "n8n-nodes-base.webhook",
                "typeVersion": 2,
                "position": [0, 0],
                "webhookId": str(uuid.uuid4()),
                "parameters": {
                    "path": handler,
                    "httpMethod": "POST",
                    "authentication": "headerAuth",
                    "responseMode": "lastNode",
                    "responseData": "firstEntryJson",
                    "options": {},
                },
                "credentials": {"httpHeaderAuth": {"id": auth["id"], "name": auth["name"]}},
            },
            {
                "id": str(uuid.uuid4()),
                "name": "Double",
                "type": "n8n-nodes-base.set",
                "typeVersion": 3.4,
                "position": [240, 0],
                "parameters": {
                    "assignments": {
                        "assignments": [
                            {
                                "id": str(uuid.uuid4()),
                                "name": "value",
                                "value": "={{ $json.body.input.quantity * 2 }}",
                                "type": "number",
                            }
                        ]
                    },
                    "options": {},
                },
            },
        ],
        "connections": {"Webhook": {"main": [[{"node": "Double", "type": "main", "index": 0}]]}},
    }
    # Hash the original export before adding the two deployment paths.
    digest = hashlib.sha256(
        json.dumps(flow, sort_keys=True, separators=(",", ":")).encode()
    ).hexdigest()
    revision = "sha256:" + digest
    event, action = flow["nodes"]
    manifest = dict(
        event,
        id=str(uuid.uuid4()),
        name="Manifest",
        webhookId=str(uuid.uuid4()),
        position=[0, 240],
        parameters=dict(event["parameters"], path=handler + "/manifest"),
    )
    event["parameters"]["path"] = handler + "/" + digest
    metadata = dict(
        action,
        id=str(uuid.uuid4()),
        name="Revision",
        position=[240, 240],
        parameters={
            "assignments": {
                "assignments": [
                    {"id": str(uuid.uuid4()), "name": k, "type": "string", "value": v}
                    for k, v in {"handler": handler, "revision": revision}.items()
                ]
            },
            "options": {},
        },
    )
    flow["nodes"].extend([manifest, metadata])
    flow["connections"]["Manifest"] = {"main": [[{"node": "Revision", "type": "main", "index": 0}]]}
    for name, data in [("credential", [auth]), ("flow", [flow])]:
        (base / (name + ".json")).write_text(json.dumps(data))
    return handler, secret, revision


@contextmanager
def local_n8n():
    with TemporaryDirectory(prefix="panelion-n8n-") as tmp:
        handler, secret, revision = seed(Path(tmp))
        env = {**os.environ, "N8N_ENCRYPTION_KEY": secrets.token_hex(32)}
        container = subprocess.check_output(
            [
                "docker",
                "run",
                "-d",
                "--init",
                "--memory=768m",
                "-p",
                "127.0.0.1::5678",
                "--env",
                "N8N_ENCRYPTION_KEY",
                "--env",
                "N8N_DIAGNOSTICS_ENABLED=false",
                "--env",
                "N8N_PERSONALIZATION_ENABLED=false",
                "--env",
                "N8N_VERSION_NOTIFICATIONS_ENABLED=false",
                "-v",
                tmp + ":/seed:ro",
                "--tmpfs",
                "/home/node/.n8n:uid=1000,gid=1000,mode=0700",
                "--entrypoint",
                "/bin/sh",
                IMAGE,
                "-ec",
                START,
            ],
            text=True,
            env=env,
        ).strip()
        try:
            addr = subprocess.check_output(
                ["docker", "port", container, "5678/tcp"], text=True
            ).strip()
            url = "http://" + addr
            client = urllib.request.build_opener(urllib.request.ProxyHandler({}))
            for _ in range(100):
                time.sleep(2)
                logs = subprocess.check_output(
                    ["docker", "logs", container], stderr=subprocess.STDOUT
                )
                if b"panelion-fixture-published" not in logs:
                    continue
                # Health can turn green before n8n has registered the published webhooks.
                try:
                    with client.open(url + "/webhook/" + handler + "/manifest", b"{}", timeout=3):
                        raise AssertionError("n8n manifest must require authentication")
                except urllib.error.HTTPError as error:
                    if error.code in (401, 403):
                        break
                    if error.code not in (404, 502, 503):
                        raise
                except OSError:
                    pass
            else:
                raise RuntimeError("n8n failed to start")
            yield url + "/webhook/", handler, secret, revision
        finally:
            subprocess.run(
                ["docker", "stop", "-t", "10", container], check=True, stdout=subprocess.DEVNULL
            )
            subprocess.run(["docker", "rm", container], check=True, stdout=subprocess.DEVNULL)
