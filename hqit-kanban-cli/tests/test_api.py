import unittest
from unittest.mock import patch
from kanban_cli.client import KanbanClient, KanbanError
from kanban_cli.cli import main
from kanban_cli.mcp import _dispatch, _tools


class ApiTests(unittest.TestCase):
    def setUp(self):
        self.client = KanbanClient("http://localhost/flexible-kanban", "test")

    def test_valid_request_preserves_query_and_body(self):
        with patch.object(self.client, "request", return_value={"id": "a"}) as call:
            self.client.api("PUT", "/app", {"appId": "a"}, {"isRelease": True})
            call.assert_called_once_with(
                "PUT", "/app", query={"appId": "a"}, body={"isRelease": True}
            )

    def test_rejects_external_or_ambiguous_paths_before_network(self):
        for path in [
            None,
            {},
            [],
            12,
            "https://evil.test",
            "//evil.test",
            "/../auth",
            "/%2e%2e/auth",
            "/app?token=x",
            "/app#x",
            "/a%5cb",
        ]:
            with self.subTest(path=path), patch.object(self.client, "request") as request:
                with self.assertRaises(KanbanError):
                    self.client.api("GET", path)
                request.assert_not_called()

    def test_method_and_query_validation(self):
        with self.assertRaises(KanbanError):
            self.client.api("PATCH", "/app")
        with self.assertRaises(KanbanError):
            self.client.api("GET", "/app", [])

    def test_cli_dispatch(self):
        with (
            patch("kanban_cli.cli._client", return_value=self.client),
            patch.object(self.client, "request", return_value=None) as call,
        ):
            self.assertEqual(
                main(
                    [
                        "api",
                        "PUT",
                        "/app",
                        "--query",
                        '{"appId":"a"}',
                        "--data",
                        '{"isRelease":true}',
                    ]
                ),
                0,
            )
            call.assert_called_once_with(
                "PUT", "/app", query={"appId": "a"}, body={"isRelease": True}
            )

    def test_mcp_schema_and_dispatch(self):
        self.assertIn("api", [t["name"] for t in _tools()])
        with patch.object(self.client, "request", return_value={"id": "a"}) as call:
            self.assertEqual(
                _dispatch(
                    self.client, "api", {"method": "POST", "path": "/app", "data": {"name": "A"}}
                ),
                {"id": "a"},
            )
            call.assert_called_once_with("POST", "/app", query=None, body={"name": "A"})
