import io
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import urllib.request
from kanban_cli import mcp
from kanban_cli.client import KanbanError, SameOriginRedirect, load_session


class SessionBoundaryTest(unittest.TestCase):
    def test_saved_token_cannot_be_reused_for_another_base(self):
        with tempfile.TemporaryDirectory() as root:
            Path(root, "token").write_text(
                json.dumps({"base": "https://first.test/api", "access_token": "private"})
            )
            with patch.dict(
                os.environ,
                {
                    "KANBAN_CONFIG": root,
                    "KANBAN_BASE": "https://second.test/api",
                    "KANBAN_TOKEN": "",
                },
            ):
                with self.assertRaises(KanbanError):
                    load_session()

    def test_explicit_token_allows_an_intentional_base_change(self):
        with tempfile.TemporaryDirectory() as root:
            with patch.dict(
                os.environ,
                {
                    "KANBAN_CONFIG": root,
                    "KANBAN_BASE": "https://second.test/api",
                    "KANBAN_TOKEN": "explicit",
                },
            ):
                self.assertEqual("explicit", load_session()["access_token"])

    def test_cross_origin_redirects_and_https_downgrade_are_rejected(self):
        request = urllib.request.Request(
            "https://first.test/api", headers={"Authorization": "Bearer private"}
        )
        for target in [
            "https://second.test/api",
            "http://first.test/api",
            "https://first.test:444/api",
        ]:
            with self.assertRaises(KanbanError):
                SameOriginRedirect().redirect_request(
                    request, io.BytesIO(), 302, "Found", {}, target
                )

    def test_same_origin_redirect_retains_authorization(self):
        request = urllib.request.Request(
            "https://first.test/api", headers={"Authorization": "Bearer private"}
        )
        redirected = SameOriginRedirect().redirect_request(
            request, io.BytesIO(), 302, "Found", {}, "https://first.test:443/next"
        )
        self.assertEqual("Bearer private", redirected.get_header("Authorization"))


class McpBoundaryTest(unittest.TestCase):
    def test_non_object_arguments_are_reported(self):
        self.assertTrue(mcp._call("apps", "invalid")["isError"])

    def test_invalid_timeout_is_reported_without_crashing(self):
        with patch(
            "kanban_cli.mcp.load_session",
            return_value={"base": "http://localhost", "access_token": "test"},
        ):
            self.assertTrue(
                mcp._call(
                    "trigger",
                    {"app": "a", "page": "p", "widget": "w", "event": "e", "timeout": "invalid"},
                )["isError"]
            )
