"""Regression tests for build dependency scope and fail-closed parsing."""

import unittest

from audit_dependencies import (
    high_findings,
    maven_plugin_realms,
    validate_declared_plugins,
    resolved_plugin_artifacts,
)


class DependencyAuditTest(unittest.TestCase):
    def test_all_reported_vulnerabilities_fail_strict_gate(self):
        result = {
            "npm": {},
            "jvm": {
                "findings": [
                    {"scopes": ["Maven available plugin metadata"], "ids": ["unused"]},
                    {
                        "scopes": ["Maven build", "Maven available plugin metadata"],
                        "ids": ["loaded"],
                    },
                    {"scopes": ["Gradle build"], "ids": ["loaded"]},
                ],
                "advisories": {
                    key: {"database_specific": {"severity": "HIGH"}} for key in ["loaded", "unused"]
                },
            },
        }
        self.assertEqual(high_findings(result), 2)
        self.assertEqual(high_findings(result, include_available=True), 2)

    def test_npm_and_runtime_critical_fail(self):
        result = {
            "npm": {"Viewer": {"metadata": {"vulnerabilities": {"high": 1, "critical": 2}}}},
            "jvm": {
                "findings": [{"scopes": ["Service runtime"], "ids": ["runtime"]}],
                "advisories": {"runtime": {"database_specific": {"severity": "CRITICAL"}}},
            },
        }
        self.assertEqual(high_findings(result), 4)

    def realm(self):
        return {
            "org.example:plugin": {
                "version": "1.0",
                "artifacts": {("org.example:plugin", "1.0"), ("lib:patched", "2.0")},
            }
        }

    def pom(self, content):
        return '<project xmlns="http://maven.apache.org/POM/4.0.0">' + content + "</project>"

    def test_plugin_management_does_not_activate_plugin(self):
        pom = self.pom(
            "<build><pluginManagement><plugins><plugin><groupId>unused</groupId><artifactId>plugin</artifactId></plugin></plugins></pluginManagement></build>"
        )
        self.assertEqual(validate_declared_plugins(pom, self.realm()), {})

    def test_unexercised_declared_plugin_fails(self):
        pom = self.pom(
            "<build><plugins><plugin><groupId>unused</groupId><artifactId>plugin</artifactId></plugin></plugins></build>"
        )
        with self.assertRaisesRegex(RuntimeError, "not exercised"):
            validate_declared_plugins(pom, self.realm())

    def test_profile_plugin_cannot_silently_escape(self):
        pom = self.pom(
            "<profiles><profile><build><plugins><plugin><groupId>unused</groupId><artifactId>plugin</artifactId></plugin></plugins></build></profile></profiles>"
        )
        with self.assertRaisesRegex(RuntimeError, "not exercised"):
            validate_declared_plugins(pom, self.realm())

    def test_override_must_match_loaded_and_resolved_graphs(self):
        pom = self.pom(
            "<build><plugins><plugin><groupId>org.example</groupId><artifactId>plugin</artifactId><dependencies><dependency><groupId>lib</groupId><artifactId>patched</artifactId><version>2.0</version></dependency></dependencies></plugin></plugins></build>"
        )
        declared = validate_declared_plugins(pom, self.realm())
        resolved = "   org.example:plugin:jar:1.0\n      lib:patched:jar:2.0\n"
        self.assertIn(
            ("lib:patched", "2.0"),
            resolved_plugin_artifacts(resolved, self.realm(), declared)["org.example:plugin"],
        )
        with self.assertRaisesRegex(RuntimeError, "overrides differ"):
            resolved_plugin_artifacts(resolved.replace("2.0", "1.0"), self.realm(), declared)
        with self.assertRaisesRegex(RuntimeError, "not loaded"):
            validate_declared_plugins(pom.replace("2.0", "1.0"), self.realm())

    def test_missing_and_unexpected_resolved_plugins_fail(self):
        for text in ["", "   unknown:plugin:jar:1.0\n", "   org.example:plugin:jar:9.0\n"]:
            with self.subTest(text=text), self.assertRaises(RuntimeError):
                resolved_plugin_artifacts(text, self.realm(), {})

    def test_realms_keep_plugin_ownership_and_classifiers(self):
        log = "[DEBUG] Created new class realm plugin>org.example:plugin:1.0\n[DEBUG]   Included: lib:native:jar:linux-x86_64:2.0\n"
        realms = maven_plugin_realms(log)
        self.assertEqual(realms["org.example:plugin"]["artifacts"], {("lib:native", "2.0")})
        with self.assertRaises(RuntimeError):
            maven_plugin_realms("[INFO] BUILD SUCCESS")

    def test_empty_realm_fails_even_with_success_marker(self):
        with self.assertRaises(RuntimeError):
            maven_plugin_realms(
                "[DEBUG] Created new class realm plugin>org.example:plugin:1.0\n[INFO] BUILD SUCCESS"
            )

    def test_all_resolved_dependencies_are_retained(self):
        text = "   org.example:plugin:jar:1.0\n      lib:extra:jar:linux-x86_64:3.0\n"
        inventory = resolved_plugin_artifacts(text, self.realm(), {})
        self.assertIn(("lib:extra", "3.0"), inventory["org.example:plugin"])
        self.assertIn(("org.example:plugin", "1.0"), inventory["org.example:plugin"])


if __name__ == "__main__":
    unittest.main()
