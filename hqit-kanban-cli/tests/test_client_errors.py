import io
import json
from pathlib import Path
import sys
import unittest
from unittest.mock import Mock, patch
import urllib.error

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from kanban_cli.client import KanbanClient, KanbanError  # noqa: E402


class ClientErrorTest(unittest.TestCase):
    def test_http_failure_preserves_original_cause(self):
        original = urllib.error.HTTPError(
            "http://localhost/service", 503, "Unavailable", {}, io.BytesIO(b"upstream unavailable")
        )
        opener = Mock()
        opener.open.side_effect = original
        with patch("kanban_cli.client._opener", return_value=opener):
            with self.assertRaises(KanbanError) as raised:
                KanbanClient("http://localhost", "").request("GET", "/service")
        self.assertIs(original, raised.exception.__cause__)
        self.assertIn("503", str(raised.exception))

    def test_non_json_success_response_has_decode_cause(self):
        response = Mock(status=200)
        response.read.return_value = b"<html>gateway response</html>"
        opener = Mock()
        opener.open.return_value = response
        with patch("kanban_cli.client._opener", return_value=opener):
            with self.assertRaises(KanbanError) as raised:
                KanbanClient("http://localhost", "").request("GET", "/service")
        self.assertIsInstance(raised.exception.__cause__, json.JSONDecodeError)

    def test_network_failure_has_an_actionable_error_and_preserves_cause(self):
        failure = urllib.error.URLError("connection refused")
        opener = Mock()
        opener.open.side_effect = failure
        with patch("kanban_cli.client._opener", return_value=opener):
            with self.assertRaises(KanbanError) as raised:
                KanbanClient("http://localhost", "").request("GET", "/service")
        self.assertIs(failure, raised.exception.__cause__)

    def test_response_is_closed_even_if_json_is_invalid(self):
        response = Mock(status=200)
        response.read.return_value = b"not JSON"
        opener = Mock()
        opener.open.return_value = response
        with patch("kanban_cli.client._opener", return_value=opener):
            with self.assertRaises(KanbanError):
                KanbanClient("http://localhost", "").request("GET", "/service")
        response.close.assert_called_once()


if __name__ == "__main__":
    unittest.main()
