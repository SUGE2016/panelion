"""Exercise the same Spectral rules and exception matching used in CI."""

import json
from pathlib import Path
import tempfile
import unittest

from check_api import violations


class ApiRulesTest(unittest.TestCase):
    def test_names_and_legacy_scope(self):
        def operation(name, query):
            return {
                "operationId": name,
                "parameters": [{"in": "query", "name": query, "schema": {"type": "string"}}],
                "responses": {"200": {"description": "Success"}},
            }

        doc = {
            "openapi": "3.1.0",
            "info": {"title": "Sample", "version": "1"},
            "servers": [{"url": "https://example.com"}],
            "paths": {
                "/api/v1/model-versions": {"get": operation("getVersions", "model-id")},
                "/api/v1/modelVersions": {"get": operation("getModels", "modelId")},
                "/api/v1/models/list": {"get": operation("listModels", "model-id")},
                "/widgets": {
                    "get": operation("getWidgets", "newParam"),
                    "patch": operation("patchWidgets", "id"),
                },
            },
        }
        with tempfile.TemporaryDirectory() as directory:
            spec = Path(directory) / "sample.json"
            spec.write_text(json.dumps(doc), encoding="utf-8")
            errors = violations(spec)
        legacy = {"product-path GET /widgets"}
        self.assertEqual(
            errors - legacy,
            {
                "product-path GET /api/v1/modelVersions",
                "product-query GET /api/v1/modelVersions modelId",
                "product-resource GET /api/v1/models/list",
                "product-query GET /widgets newParam",
                "product-path PATCH /widgets",
            },
        )


if __name__ == "__main__":
    unittest.main()
