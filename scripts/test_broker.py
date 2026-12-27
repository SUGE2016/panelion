"""Exercise optional AMQP with an isolated broker, a fresh Service and a real SSE client."""

import base64
import json
import os
import secrets
import subprocess
import time
import urllib.request

from service_fixture import ServiceFixture


def main():
    password = secrets.token_hex(24)
    auth = base64.b64encode(f"smoke:{password}".encode()).decode()
    container = subprocess.check_output(
        [
            "docker",
            "run",
            "--rm",
            "-d",
            "-p",
            "127.0.0.1::5672",
            "-p",
            "127.0.0.1::15672",
            "-e",
            "RABBITMQ_DEFAULT_USER=smoke",
            "-e",
            "RABBITMQ_DEFAULT_PASS",
            os.getenv("KANBAN_TEST_BROKER_IMAGE", "rabbitmq:4-management"),
        ],
        env={**os.environ, "RABBITMQ_DEFAULT_PASS": password},
        text=True,
    ).strip()
    try:

        def port(inner):
            return int(
                subprocess.check_output(["docker", "port", container, str(inner)], text=True)
                .strip()
                .rsplit(":", 1)[1]
            )

        api = f"http://127.0.0.1:{port(15672)}/api"

        def broker(path, data=None):
            req = urllib.request.Request(
                api + path,
                headers={"Authorization": "Basic " + auth, "Content-Type": "application/json"},
                data=json.dumps(data).encode() if data else None,
            )
            with urllib.request.urlopen(req, timeout=5) as response:
                return json.load(response)

        for _ in range(60):
            try:
                if broker("/overview"):
                    break
            except OSError:
                time.sleep(1)
        else:
            raise TimeoutError("RabbitMQ startup failed")
        env = {"KANBAN_BROKER_URL": f"amqp://smoke:{password}@127.0.0.1:{port(5672)}"}
        with ServiceFixture(env) as service:
            token = service.login()["access_token"]
            req = urllib.request.Request(
                service.base + "/realtime/stream",
                headers={"Authorization": "Bearer " + token, "Accept": "text/event-stream"},
            )
            with urllib.request.urlopen(req, timeout=12) as stream:
                message = {
                    "eventName": "broker-test",
                    "instanceId": "example",
                    "data": {"quantity": 7},
                }
                assert broker(
                    "/exchanges/%2F/fitsUi.exchange/publish",
                    {
                        "properties": {"content_type": "text/plain"},
                        "routing_key": "",
                        "payload": json.dumps(message),
                        "payload_encoding": "string",
                    },
                )["routed"]
                for line in stream:
                    if line.startswith(b"data:") and json.loads(line[5:]) == message:
                        print("PASS: real RabbitMQ exchange -> Service -> authenticated SSE")
                        break
                else:
                    raise AssertionError("Missing AMQP event")
    finally:
        subprocess.run(
            ["docker", "stop", "-t", "5", container], check=True, stdout=subprocess.DEVNULL
        )


if __name__ == "__main__":
    main()
