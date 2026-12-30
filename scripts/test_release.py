"""Exercise the release allowlist and archive checks without a native build."""

import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

from release import PREFIX, VERSION, verify


class ReleaseTest(unittest.TestCase):
    def setUp(self):
        directory = TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.out = Path(directory.name)
        for suffix, name in [
            ("viewer.zip", "index.html"),
            ("manager.zip", "index.html"),
            ("android.apk", "AndroidManifest.xml"),
            ("cli-mcp.zip", "kanban_cli/mcp.py"),
            ("service.jar", "META-INF/MANIFEST.MF"),
        ]:
            with ZipFile(self.out / (PREFIX + suffix), "w") as archive:
                archive.writestr(name, "Start-Class: Example")
        with ZipFile(self.out / (PREFIX + "source.zip"), "w") as archive:
            archive.writestr(
                f"panelion-{VERSION}/PROJECT-METADATA.json",
                json.dumps({"release_version": VERSION}),
            )
        with ZipFile(self.out / (PREFIX + "widgets.zip"), "w") as archive:
            archive.writestr("manifest.json", '{"widgets":[{"file":"example.js"}]}')
            archive.writestr("example.js", "example")
        (self.out / (PREFIX + "windows-x64-setup.exe")).write_bytes(b"MZ")

    def test_checksums(self):
        verify(self.out, True)
        self.assertEqual(len((self.out / "SHA256SUMS").read_text().splitlines()), 8)

    def test_reject_extra_file(self):
        (self.out / "unlisted.txt").touch()
        with self.assertRaises(ValueError):
            verify(self.out, True)

    def test_reject_missing_widget(self):
        with ZipFile(self.out / (PREFIX + "widgets.zip"), "w") as archive:
            archive.writestr("manifest.json", '{"widgets":[{"file":"missing.js"}]}')
        with self.assertRaises(ValueError):
            verify(self.out, True)


if __name__ == "__main__":
    unittest.main()
