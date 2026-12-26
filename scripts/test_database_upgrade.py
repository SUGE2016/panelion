"""Isolated database upgrade and rollback tests. Requires Docker and an older JAR."""

import contextlib
import importlib.util
import os
from pathlib import Path
import secrets
import shutil
import sqlite3
import subprocess
import time
import unittest

from service_fixture import ROOT, ServiceFixture


@contextlib.contextmanager
def database(kind):
    password = secrets.token_urlsafe(24)
    image = "postgres:16-alpine" if kind == "postgres" else "mysql:8.0"
    port = "5432" if kind == "postgres" else "3306"
    options = (
        [
            "-e",
            "POSTGRES_USER=kanban",
            "-e",
            "POSTGRES_DB=kanban",
            "-e",
            "POSTGRES_PASSWORD=" + password,
        ]
        if kind == "postgres"
        else [
            "-e",
            "MYSQL_DATABASE=kanban",
            "-e",
            "MYSQL_USER=kanban",
            "-e",
            "MYSQL_PASSWORD=" + password,
            "-e",
            "MYSQL_ROOT_PASSWORD=" + password,
        ]
    )
    identifier = subprocess.check_output(
        [
            "docker",
            "run",
            "--rm",
            "-d",
            "--memory",
            "768m",
            "--label",
            "kanban-isolated-test=true",
            "-p",
            "127.0.0.1::" + port,
        ]
        + options
        + [image],
        text=True,
    ).strip()
    try:
        exposed = (
            subprocess.check_output(["docker", "port", identifier, port + "/tcp"], text=True)
            .strip()
            .rsplit(":", 1)[1]
        )
        for _ in range(120):
            command = (
                ["pg_isready", "-U", "kanban"]
                if kind == "postgres"
                else ["mysqladmin", "ping", "-h127.0.0.1", "-uroot", "-p" + password]
            )
            result = subprocess.run(["docker", "exec", identifier] + command, capture_output=True)
            if result.returncode == 0:
                break
            time.sleep(1)
        else:
            raise TimeoutError("Isolated database did not become ready")
        protocol = "postgresql" if kind == "postgres" else "mysql"
        url = f"jdbc:{protocol}://127.0.0.1:{exposed}/kanban"
        if kind == "mysql":
            url += "?allowPublicKeyRetrieval=true&useSSL=false"
        yield {
            "KANBAN_DB": kind,
            "KANBAN_DB_URL": url,
            "KANBAN_DB_USER": "kanban",
            "KANBAN_DB_PASSWORD": password,
            "SPRING_DATASOURCE_URL": url,
            "SPRING_DATASOURCE_USERNAME": "kanban",
            "SPRING_DATASOURCE_PASSWORD": password,
            "SPRING_DATASOURCE_DRIVER_CLASS_NAME": "org.postgresql.Driver"
            if kind == "postgres"
            else "com.mysql.cj.jdbc.Driver",
            "SPRING_JPA_HIBERNATE_DDL_AUTO": "update",
        }
    finally:
        subprocess.run(
            ["docker", "rm", "-f", identifier],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            check=True,
        )


class DatabaseUpgradeTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.old_jar = os.environ.get("KANBAN_BASELINE_JAR")
        if not cls.old_jar or not Path(cls.old_jar).is_file():
            raise RuntimeError("Set KANBAN_BASELINE_JAR to the previous release JAR")
        cls.new_jar = next(
            (ROOT / "maps-flexible-kanban-service/target").glob("maps-flexible-kanban-*.jar")
        )

    def panel(self, service, token, page_id, published):
        path = f"/panels?type={int(published)}&view=list&idType=page&id={page_id}"
        panels = service.call(path, token=token)[1]["result"]
        return next(panel for panel in panels if panel.get("components"))

    def publish_panel(self, service, token, app_id, page_id, count, style_size):
        panel = self.panel(service, token, page_id, False)
        widget = service.call("/widgets/list", token=token)[1]["result"][0]
        for index in range(len(panel["components"]), count):
            body = {"widgetId": widget["id"], "panelId": panel["id"], "index": index, "data": {}}
            self.assertEqual(0, service.call("/widgets", "POST", body, token)[1]["code"])
        # A single entry makes the serialized JSON length deterministic across databases.
        styles = {"label": "面" * (style_size - len('{"label":""}'))}
        path = "/panelsForPage/" + panel["id"]
        updated = service.call(path, "POST", {**panel, "styles": styles}, token)[1]
        self.assertEqual(0, updated["code"])
        draft = self.panel(service, token, page_id, False)
        ids = [item["id"] for item in draft["components"]]
        self.assertEqual(count, len(set(ids)))
        self.assertEqual(count * 33 - 1, len(",".join(ids)))
        result = service.call("/app/publishApp", "POST", {"id": app_id}, token)[1]
        self.assertEqual(0, result["code"])
        self.assert_snapshot(service, token, page_id, ids, styles)
        return ids, styles

    def assert_snapshot(self, service, token, page_id, ids, styles):
        published = self.panel(service, token, page_id, True)
        self.assertEqual(ids, [item["id"] for item in published["components"]])
        self.assertEqual(styles, published["styles"])

    def seed(self, service):
        token = service.login()["access_token"]
        _, response = service.call("/widgetGroups", "POST", {"name": "pre-upgrade"}, token)
        self.assertEqual(0, response["code"])
        spec = importlib.util.spec_from_file_location(
            "database_demo", ROOT / "examples/create_demo.py"
        )
        demo = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(demo)
        demo.BASE = service.base
        board = demo.create(token)
        snapshot = self.publish_panel(service, token, board["app_id"], board["page_id"], 7, 255)
        return token, response["result"]["id"], board["app_id"], board["page_id"], snapshot

    def verify_upgrade(self, service, token, identifier, app_id, page_id, snapshot):
        service.restart(self.new_jar)
        self.assert_snapshot(service, token, page_id, *snapshot)
        self.publish_panel(service, token, app_id, page_id, 8, 256)
        large = self.publish_panel(service, token, app_id, page_id, 16, 4096)
        apps = service.call("/app/list?type=1&isRelease=true", token=token)[1]["result"]
        self.assertTrue(any(row["id"] == app_id for row in apps))
        panels = service.call("/panels?type=1&view=list&idType=page&id=" + page_id, token=token)[1][
            "result"
        ]
        self.assertTrue(any(panel.get("components") for panel in panels))
        self.assertTrue(
            any(
                row["id"] == identifier and row["name"] == "pre-upgrade"
                for row in service.call("/widgetGroups", token=token)[1]["result"]
            )
        )
        status, body = service.call(
            "/widgetGroups?groupId=" + identifier, "PUT", {"name": "post-upgrade"}, token
        )
        self.assertEqual((200, 0), (status, body["code"]))
        service.restart()
        self.assert_snapshot(service, token, page_id, *large)
        self.assertTrue(
            any(
                row["id"] == identifier and row["name"] == "post-upgrade"
                for row in service.call("/widgetGroups", token=token)[1]["result"]
            )
        )
        self.assertEqual(
            0, service.call("/widgetGroups?groupId=" + identifier, "DELETE", token=token)[1]["code"]
        )

    def test_sqlite_upgrade_restart_and_backup_rollback(self):
        with ServiceFixture(jar=self.old_jar) as service:
            token, identifier, app_id, page_id, snapshot = self.seed(service)
            service.stop_service()
            backup = service.directory / "pre-upgrade.db"
            with (
                sqlite3.connect(service.directory / "test.db") as source,
                sqlite3.connect(backup) as target,
            ):
                source.backup(target)
            self.verify_upgrade(service, token, identifier, app_id, page_id, snapshot)
            service.stop_service()
            shutil.copyfile(backup, service.directory / "test.db")
            service.restart(self.old_jar)
            self.assert_snapshot(service, token, page_id, *snapshot)
            self.assertTrue(
                any(
                    row["id"] == identifier and row["name"] == "pre-upgrade"
                    for row in service.call("/widgetGroups", token=token)[1]["result"]
                )
            )

    def test_postgres_upgrade_and_restart(self):
        with database("postgres") as env, ServiceFixture(db_env=env, jar=self.old_jar) as service:
            self.verify_upgrade(service, *self.seed(service))

    def test_mysql_upgrade_and_restart(self):
        with database("mysql") as env, ServiceFixture(db_env=env, jar=self.old_jar) as service:
            self.verify_upgrade(service, *self.seed(service))


if __name__ == "__main__":
    unittest.main(verbosity=2)
