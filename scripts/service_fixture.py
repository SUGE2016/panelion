"""Temporary local service and S3 processes shared by integration tests."""

import base64
import json
import os
from pathlib import Path
import secrets
import socket
import subprocess
import tempfile
import time
import urllib.error
import urllib.request

ROOT = Path(__file__).resolve().parents[1]


def free_port():
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]


class ServiceFixture:
    def __init__(self, db_env=None, jar=None):
        self.db_env = db_env or {}
        self.jar = jar
        self.temp = tempfile.TemporaryDirectory(prefix="kanban-integration-")
        self.directory = Path(self.temp.name)
        self.processes = []
        self.logs = []
        self.password = secrets.token_urlsafe(24)
        self.port = free_port()
        self.base = f"http://127.0.0.1:{self.port}/flexible-kanban"

    def start_process(self, command, name, env=None):
        log = (self.directory / (name + ".log")).open("w")
        self.logs.append(log)
        process = subprocess.Popen(command, cwd=self.directory, env=env, stdout=log, stderr=log)
        self.processes.append(process)
        return process

    def __enter__(self):
        try:
            storage_port = free_port()
            while storage_port == self.port:
                storage_port = free_port()
            access = "local-test"
            secret = secrets.token_urlsafe(32)
            s3 = os.environ.get("KANBAN_TEST_S3", str(ROOT / "s3box/target/release/s3box"))
            storage = self.start_process(
                [
                    s3,
                    "--bind",
                    f"127.0.0.1:{storage_port}",
                    "--data-dir",
                    str(self.directory / "objects"),
                    "--access-key",
                    access,
                    "--secret-key=" + secret,
                ],
                "s3",
            )
            jar = self.jar or os.environ.get("KANBAN_TEST_JAR")
            if not jar:
                jar = str(
                    next(
                        (ROOT / "maps-flexible-kanban-service/target").glob(
                            "maps-flexible-kanban-*.jar"
                        )
                    )
                )
            java = (
                str(Path(os.environ["JAVA_HOME"]) / "bin/java")
                if os.environ.get("JAVA_HOME")
                else "java"
            )
            env = os.environ.copy()
            env.update(
                KANBAN_ADMIN_PASSWORD=self.password,
                KANBAN_AUTH_SECRET=base64.b64encode(secrets.token_bytes(32)).decode(),
                KANBAN_DB_URL="jdbc:sqlite:" + str(self.directory / "test.db"),
                KANBAN_BROKER_URL="",
                KANBAN_LICENSE_REQUIRED="false",
                S3_ENDPOINT=f"http://127.0.0.1:{storage_port}",
                S3_ACCESS_KEY=access,
                S3_SECRET_KEY=secret,
                S3_BUCKET="demo",
            )
            env.update(self.db_env)
            self.service_environment = env
            self.service_command = [
                java,
                "-jar",
                str(Path(jar).resolve()),
                "--server.address=127.0.0.1",
                "--server.port=" + str(self.port),
            ]
            self.storage_process = storage
            self.service_process = self.start_process(self.service_command, "service", env)
            return self.wait_ready(storage, self.service_process)
        except BaseException:
            self.close()
            raise

    def wait_ready(self, storage, process):
        for _ in range(240):
            if storage.poll() is not None:
                raise RuntimeError("Object storage exited before readiness")
            try:
                if self.call("/widgetGroups")[0] == 401:
                    # HTTP filters start before the ApplicationRunner creates admin.
                    try:
                        self.login()
                    except AssertionError:
                        pass
                    else:
                        return self
            except OSError:
                pass
            if process.poll() is not None:
                raise RuntimeError("Service exited before readiness")
            time.sleep(0.25)
        raise TimeoutError("Service startup timed out")

    def stop_service(self):
        if self.service_process.poll() is None:
            self.service_process.terminate()
            self.service_process.wait(timeout=20)

    def restart(self, jar=None):
        self.stop_service()
        if jar is not None:
            self.service_command[2] = str(Path(jar).resolve())
        self.service_process = self.start_process(
            self.service_command, "restart-" + str(len(self.processes)), self.service_environment
        )
        return self.wait_ready(self.storage_process, self.service_process)

    def call(self, path, method="GET", body=None, token=None):
        headers = {"Content-Type": "application/json"}
        if token:
            headers["Authorization"] = "Bearer " + token
        request = urllib.request.Request(
            self.base + path,
            method=method,
            headers=headers,
            data=None if body is None else json.dumps(body).encode(),
        )
        try:
            with urllib.request.urlopen(request, timeout=20) as response:
                return response.status, json.load(response)
        except urllib.error.HTTPError as error:
            return error.code, json.loads(error.read() or "{}")

    def login(self, username="admin", password=None):
        status, body = self.call(
            "/auth/login", "POST", {"username": username, "password": password or self.password}
        )
        if status != 200 or body.get("code") != 0:
            raise AssertionError("Test login failed")
        return body["result"]

    def close(self):
        for process in reversed(self.processes):
            if process.poll() is None:
                process.terminate()
                try:
                    process.wait(timeout=20)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait()
        for log in self.logs:
            log.close()
        self.temp.cleanup()

    def __exit__(self, *_args):
        self.close()
