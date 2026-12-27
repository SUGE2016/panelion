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
    with database_server(kind) as (_, env):
        yield env


@contextlib.contextmanager
def database_server(kind):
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
        yield (
            identifier,
            {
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
            },
        )
    finally:
        subprocess.run(
            ["docker", "rm", "-f", identifier],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            check=True,
        )


def database_io(kind, container, *, sql=None, dump=None):
    """Only operate on the test container, using its own credentials and matching client."""
    command = ["docker", "exec", "-i", container]
    if kind == "postgres":
        if sql is None and dump is None:
            command += ["pg_dump", "-U", "kanban", "-d", "kanban"]
        else:
            command += ["psql", "-XAt", "-v", "ON_ERROR_STOP=1", "-U", "kanban", "-d", "kanban"]
    else:
        command += ["sh", "-ec", 'export MYSQL_PWD="$MYSQL_PASSWORD"; exec "$@"', "sh"]
        if sql is None and dump is None:
            command += [
                "mysqldump",
                "--single-transaction",
                "--no-tablespaces",
                "--set-gtid-purged=OFF",
                "--skip-add-drop-table",
                "-ukanban",
                "kanban",
            ]
        else:
            command += ["mysql", "-BN", "-ukanban", "kanban"]
    return subprocess.check_output(command, input=sql.encode() if sql else dump, timeout=90)


def indexes(kind, container):
    sql = (
        "SELECT indexdef FROM pg_indexes WHERE schemaname='public' ORDER BY indexdef;"
        if kind == "postgres"
        else "SELECT table_name, index_name, non_unique, seq_in_index, column_name "
        "FROM information_schema.statistics WHERE table_schema=DATABASE() ORDER BY 1,2,4;"
    )
    return database_io(kind, container, sql=sql)


class DatabaseUpgradeTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.old_jar = os.environ.get("KANBAN_BASELINE_JAR")
        if not cls.old_jar or not Path(cls.old_jar).is_file():
            raise RuntimeError("Set KANBAN_BASELINE_JAR to the previous release JAR")
        cls.new_jar = os.environ.get("KANBAN_TEST_JAR") or next(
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
        for resource_id in ids:
            self.assertRegex(resource_id, r"^[0-9a-f]{32}$")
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

    def verify_restored_access(self, service, app_id, page_id):
        reader = service.login("reader")["access_token"]
        self.assertEqual(200, service.call("/pages/" + page_id, token=reader)[0])
        self.assertEqual(403, service.call("/app/publishApp", "POST", {"id": app_id}, reader)[0])

    def verify_server_rollback(self, kind):
        with (
            database_server(kind) as (source, env),
            ServiceFixture(
                db_env={**env, "KANBAN_ACCESS_MODE": "controlled"}, jar=self.old_jar
            ) as service,
        ):
            token, identifier, app_id, page_id, snapshot = self.seed(service)
            user = {"userName": "reader", "passWord": service.password}
            self.assertEqual(0, service.call("/auth/register", "POST", user, token)[1]["code"])
            grant = f"/api/access/apps/{app_id}/grants/reader"
            self.assertEqual(200, service.call(grant, "PUT", ["read"], token)[0])
            self.verify_restored_access(service, app_id, page_id)
            widget = service.call("/widgets/list", token=token)[1]["result"][0]
            script = widget["src"]
            expected = (ROOT / "examples/dashboard.js").read_text()
            self.assertEqual(expected, service.call(script, token=token)[1]["result"])

            # Stop the only writer before capturing both stores at one logical point.
            service.stop_service()
            before = indexes(kind, source)
            self.assertTrue(before.strip())
            backup = database_io(kind, source)
            objects = shutil.copytree(service.directory / "objects", service.directory / "backup")
            self.verify_upgrade(service, token, identifier, app_id, page_id, snapshot)
            service.stop_service()

            # Verify indexes before Hibernate can repair a missing one. Never restore over source.
            with database_server(kind) as (target, fresh):
                database_io(kind, target, dump=backup)
                self.assertEqual(before, indexes(kind, target))
                restored = ServiceFixture(
                    db_env={**fresh, "KANBAN_ACCESS_MODE": "controlled"}, jar=self.old_jar
                )
                restored.password = service.password
                shutil.copytree(objects, restored.directory / "objects")
                with restored:
                    admin = restored.login()["access_token"]
                    self.assert_snapshot(restored, admin, page_id, *snapshot)
                    self.verify_restored_access(restored, app_id, page_id)
                    groups = restored.call("/widgetGroups", token=admin)[1]["result"]
                    self.assertTrue(
                        any(
                            row["id"] == identifier and row["name"] == "pre-upgrade"
                            for row in groups
                        )
                    )
                    saved = restored.call("/widgets/list", token=admin)[1]["result"]
                    self.assertTrue(
                        any(w["id"] == widget["id"] and w["src"] == script for w in saved)
                    )
                    self.assertEqual(expected, restored.call(script, token=admin)[1]["result"])

    def test_postgres_upgrade_and_restart(self):
        self.verify_server_rollback("postgres")

    def test_mysql_upgrade_and_restart(self):
        self.verify_server_rollback("mysql")


if __name__ == "__main__":
    unittest.main(verbosity=2)
